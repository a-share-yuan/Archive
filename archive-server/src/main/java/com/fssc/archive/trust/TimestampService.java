package com.fssc.archive.trust;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cms.SignerInformationVerifier;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;
import org.bouncycastle.tsp.TimeStampToken;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class TimestampService {

    public static final String VERIFIED = "VERIFIED";
    public static final String NOT_CONFIGURED = "NOT_CONFIGURED";
    public static final String DISABLED = "DISABLED";
    public static final String UNAVAILABLE = "UNAVAILABLE";
    public static final String UNTRUSTED = "UNTRUSTED";
    public static final String FAILED = "FAILED";

    private final ArchiveTrustProperties properties;
    private final TrustStoreService trustStore;
    private final HttpClient httpClient;

    public TimestampService(ArchiveTrustProperties properties, TrustStoreService trustStore) {
        this.properties = properties;
        this.trustStore = trustStore;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(1, properties.getConnectTimeoutSeconds())))
                .build();
    }

    public TimestampResult timestamp(String archiveHash) {
        if (!properties.isEnabled()) {
            return new TimestampResult(DISABLED, null, null, null, "可信时间戳未启用");
        }
        if (properties.getTsaUrl() == null || properties.getTsaUrl().isBlank()) {
            return new TimestampResult(NOT_CONFIGURED, null, null, null, "未配置 TSA 服务地址");
        }
        if (archiveHash == null || archiveHash.isBlank()) {
            return new TimestampResult(FAILED, null, null, null, "归档哈希为空，无法取戳");
        }
        try {
            TimeStampRequestGenerator generator = new TimeStampRequestGenerator(
                    new org.bouncycastle.operator.DefaultDigestAlgorithmIdentifierFinder());
            BigInteger nonce = new BigInteger(64, new SecureRandom());
            TimeStampRequest request = generator.generate(
                    org.bouncycastle.asn1.nist.NISTObjectIdentifiers.id_sha256,
                    MessageDigest.getInstance("SHA-256").digest(archiveHash.getBytes(StandardCharsets.UTF_8)),
                    nonce);
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(properties.getTsaUrl()))
                    .timeout(Duration.ofSeconds(Math.max(1, properties.getReadTimeoutSeconds())))
                    .header("Content-Type", "application/timestamp-query")
                    .header("Accept", "application/timestamp-reply")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(request.getEncoded()));
            if (properties.getTsaUsername() != null && !properties.getTsaUsername().isBlank()) {
                String credentials = properties.getTsaUsername() + ":" + properties.getTsaPassword();
                builder.header("Authorization", "Basic " + Base64.getEncoder()
                        .encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
            }
            HttpResponse<byte[]> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                return new TimestampResult(UNAVAILABLE, null, null, null,
                        "TSA 服务返回 HTTP " + response.statusCode());
            }
            return verifyResponse(request, response.body());
        } catch (Exception ex) {
            log.warn("TSA 取戳失败，归档按 fail-soft 继续: {}", ex.getClass().getSimpleName());
            return new TimestampResult(UNAVAILABLE, null, null, null,
                    "TSA 服务不可用：" + safeMessage(ex));
        }
    }

    public TimestampResult verifyResponse(TimeStampRequest request, byte[] responseBytes) {
        try {
            TimeStampResponse response = new TimeStampResponse(responseBytes);
            if (response.getStatus() != 0) {
                return new TimestampResult(FAILED, null, null, null, "TSA 拒绝取戳请求");
            }
            response.validate(request);
            TimeStampToken token = response.getTimeStampToken();
            if (token == null) {
                return new TimestampResult(FAILED, null, null, null, "TSA 响应未包含时间戳令牌");
            }
            Collection<org.bouncycastle.cert.X509CertificateHolder> signerCertificates =
                    token.getCertificates().getMatches(token.getSID());
            if (signerCertificates.isEmpty()) {
                return new TimestampResult(FAILED, null, null, null, "TSA 令牌缺少签名证书");
            }
            SignerInformationVerifier verifier = new JcaSimpleSignerInfoVerifierBuilder()
                    .setProvider("BC")
                    .build(signerCertificates.iterator().next());
            if (!token.isSignatureValid(verifier)) {
                return new TimestampResult(FAILED, null, null, null, "TSA 令牌签名无效");
            }
            JcaX509CertificateConverter converter = new JcaX509CertificateConverter().setProvider("BC");
            List<X509Certificate> chain = token.getCertificates().getMatches(null).stream().map(holder -> {
                try {
                    return converter.getCertificate(holder);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }).toList();
            X509Certificate signer = converter.getCertificate(signerCertificates.iterator().next());
            String serial = token.getTimeStampInfo().getSerialNumber().toString();
            Date issuedAt = token.getTimeStampInfo().getGenTime();
            trustStore.validateSigner(signer, chain);
            return new TimestampResult(VERIFIED, serial,
                    issuedAt.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime(),
                    responseBytes, "TSA 令牌签名、请求匹配与证书链验证通过");
        } catch (Exception ex) {
            return new TimestampResult(UNTRUSTED, null, null, null,
                    "TSA 响应未通过可信验证：" + safeMessage(ex));
        }
    }

    private static String safeMessage(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.length() > 300 ? ex.getClass().getSimpleName() : message;
    }

    public record TimestampResult(String status, String serialNumber, java.time.LocalDateTime issuedAt,
                                   byte[] token, String message) {
    }
}
