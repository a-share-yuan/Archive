package com.fssc.archive.storage;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;

import lombok.extern.slf4j.Slf4j;

/**
 * S3 兼容对象存储实现（MinIO / 阿里云 OSS S3 兼容 / AWS S3）。
 *
 * <p>配置项：{@code archive.storage.provider=s3}，以及
 * {@code archive.storage.s3.endpoint/bucket/region/access-key/secret-key/path-style}。
 * 未配置完整时 fail-closed（抛业务异常），不会静默降级到本机目录。</p>
 */
@Slf4j
@Component
public class S3ObjectStorage implements ArchiveObjectStorage {

    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
            .withZone(ZoneOffset.UTC);
    private static final String EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    private static final String ALGORITHM = "AWS4-HMAC-SHA256";

    private final String endpoint;
    private final String bucket;
    private final String region;
    private final String accessKey;
    private final String secretKey;
    private final boolean pathStyle;
    private final HttpClient client;

    public S3ObjectStorage(
            @Value("${archive.storage.s3.endpoint:}") String endpoint,
            @Value("${archive.storage.s3.bucket:}") String bucket,
            @Value("${archive.storage.s3.region:us-east-1}") String region,
            @Value("${archive.storage.s3.access-key:}") String accessKey,
            @Value("${archive.storage.s3.secret-key:}") String secretKey,
            @Value("${archive.storage.s3.path-style:true}") boolean pathStyle) {
        this.endpoint = endpoint == null ? "" : endpoint.trim();
        this.bucket = bucket == null ? "" : bucket.trim();
        this.region = region == null || region.isBlank() ? "us-east-1" : region.trim();
        this.accessKey = accessKey == null ? "" : accessKey.trim();
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.pathStyle = pathStyle;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String provider() {
        return "s3";
    }

    @Override
    public void put(String objectKey, Path source, long size, String sha256Hex) throws IOException {
        ensureConfigured(objectKey);
        String payloadHash = sha256Hex == null || sha256Hex.isBlank() ? sha256Hex(source) : sha256Hex;
        HttpRequest request = signedRequest("PUT", objectKey, payloadHash,
                HttpRequest.BodyPublishers.ofFile(source));
        HttpResponse<InputStream> response = send(request, BodyHandlers.ofInputStream());
        try (InputStream ignored = response.body()) {
            expectSuccess(response.statusCode(), "上传对象");
        }
    }

    @Override
    public InputStream get(String objectKey) throws IOException {
        ensureConfigured(objectKey);
        HttpRequest request = signedRequest("GET", objectKey, EMPTY_SHA256, HttpRequest.BodyPublishers.noBody());
        HttpResponse<InputStream> response = send(request, BodyHandlers.ofInputStream());
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            return response.body();
        }
        try (InputStream ignored = response.body()) {
            throw new IOException("对象存储读取失败，HTTP " + response.statusCode());
        }
    }

    @Override
    public boolean exists(String objectKey) throws IOException {
        ensureConfigured(objectKey);
        HttpRequest request = signedRequest("HEAD", objectKey, EMPTY_SHA256, HttpRequest.BodyPublishers.noBody());
        HttpResponse<Void> response = send(request, BodyHandlers.discarding());
        int code = response.statusCode();
        if (code >= 200 && code < 300) {
            return true;
        }
        if (code == 404) {
            return false;
        }
        throw new IOException("对象存储探测失败，HTTP " + code);
    }

    @Override
    public void delete(String objectKey) throws IOException {
        ensureConfigured(objectKey);
        HttpRequest request = signedRequest("DELETE", objectKey, EMPTY_SHA256, HttpRequest.BodyPublishers.noBody());
        HttpResponse<Void> response = send(request, BodyHandlers.discarding());
        int code = response.statusCode();
        if (!((code >= 200 && code < 300) || code == 404)) {
            throw new IOException("对象存储删除失败，HTTP " + code);
        }
    }

    private void ensureConfigured(String objectKey) {
        if (endpoint.isBlank() || bucket.isBlank() || accessKey.isBlank() || secretKey.isBlank()) {
            throw new BizException(ErrorCode.SYSTEM_ERROR,
                    "对象存储 S3 未配置完整（endpoint/bucket/access-key/secret-key）");
        }
        if (bucket.contains("/") || endpoint.startsWith(" ") || !endpoint.startsWith("http")) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "对象存储 S3 endpoint 或 bucket 配置不合法");
        }
        if (objectKeyContainsTraversal(objectKey)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "对象键不合法");
        }
    }

    private static boolean objectKeyContainsTraversal(String key) {
        if (key == null || key.isBlank() || key.length() > 512) {
            return true;
        }
        for (String part : key.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                return true;
            }
        }
        return false;
    }

    private HttpRequest signedRequest(String method, String objectKey, String payloadHash,
                                      HttpRequest.BodyPublisher body) {
        Target target = target(objectKey);
        String amzDate = AMZ_DATE.format(Instant.now());
        String date = DATE.format(Instant.now());
        String scope = date + "/" + region + "/s3/aws4_request";
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";
        String canonicalHeaders = "host:" + target.hostHeader() + "\n"
                + "x-amz-content-sha256:" + payloadHash + "\n"
                + "x-amz-date:" + amzDate + "\n";
        String canonicalRequest = method + "\n" + target.canonicalUri() + "\n\n"
                + canonicalHeaders + "\n" + signedHeaders + "\n" + payloadHash;
        String stringToSign = ALGORITHM + "\n" + amzDate + "\n" + scope + "\n"
                + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));
        byte[] signingKey = signingKey(date);
        String signature = HexFormat.of().formatHex(hmac(signingKey, stringToSign));
        String authorization = ALGORITHM + " Credential=" + accessKey + "/" + scope
                + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;
        return HttpRequest.newBuilder(target.uri())
                .timeout(Duration.ofSeconds(60))
                .method(method, body)
                .header("x-amz-content-sha256", payloadHash)
                .header("x-amz-date", amzDate)
                .header("Authorization", authorization)
                .build();
    }

    private Target target(String objectKey) {
        URI base = URI.create(endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint);
        String scheme = base.getScheme();
        String host = base.getHost();
        int port = base.getPort();
        String hostWithPort = port > 0 ? host + ":" + port : host;
        String basePath = base.getPath() == null || base.getPath().equals("/") ? "" : base.getPath();
        String encodedKey = encodePath(objectKey);
        if (pathStyle) {
            String canonicalUri = basePath + "/" + encodeSegment(bucket) + "/" + encodedKey;
            return new Target(URI.create(scheme + "://" + hostWithPort + canonicalUri), canonicalUri, hostWithPort);
        }
        String virtualHost = encodeSegment(bucket) + "." + hostWithPort;
        String canonicalUri = basePath + "/" + encodedKey;
        return new Target(URI.create(scheme + "://" + virtualHost + canonicalUri), canonicalUri, virtualHost);
    }

    private static String encodePath(String key) {
        String[] parts = key.split("/", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                out.append('/');
            }
            out.append(encodeSegment(parts[i]));
        }
        return out.toString();
    }

    private static String encodeSegment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
    }

    private byte[] signingKey(String date) {
        byte[] kDate = hmac(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), date);
        byte[] kRegion = hmac(kDate, region);
        byte[] kService = hmac(kRegion, "s3");
        return hmac(kService, "aws4_request");
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("S3 签名失败", ex);
        }
    }

    private static String sha256Hex(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) throws IOException {
        try {
            return client.send(request, handler);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("对象存储请求被中断", ex);
        }
    }

    private void expectSuccess(int code, String action) throws IOException {
        if (code < 200 || code >= 300) {
            throw new IOException("对象存储" + action + "失败，HTTP " + code);
        }
    }

    private record Target(URI uri, String canonicalUri, String hostHeader) {
    }
}
