package com.fssc.archive.inbound.service;

import org.springframework.stereotype.Component;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;

/**
 * 外部业务系统入站签名校验。
 *
 * <p>签名原文：{@code <ts>.<channelCode>.<method>.<path>.<bodyDigest>}。
 * dual/sm 模式的 bodyDigest 使用 SM3，legacy 模式使用 SHA-256。
 */
@Component
public class InboundSignatureVerifier {

    public static final String H_CHANNEL = "X-Archive-Inbound-Channel";
    public static final String H_TIMESTAMP = "X-Archive-Inbound-Ts";
    public static final String H_SIGNATURE = "X-Archive-Inbound-Signature";

    private final ArchiveCryptoService crypto;

    public InboundSignatureVerifier(ArchiveCryptoService crypto) {
        this.crypto = crypto;
    }

    public String sign(String secret, long ts, String channelCode, String method, String path, String body) {
        String algorithm = crypto.writesSm3() ? ArchiveCryptoService.SM3 : ArchiveCryptoService.SHA256;
        return crypto.currentSignaturePrefix() + crypto.hmacHex(
                algorithm, secret, canonical(ts, channelCode, method, path, body, algorithm));
    }

    public String verify(String secret, String tsHeader, String sigHeader,
                         String channelCode, String method, String path, String body,
                         long nowEpoch, long maxSkew) {
        if (channelCode == null || channelCode.isBlank()) return "missing " + H_CHANNEL;
        if (tsHeader == null || tsHeader.isBlank()) return "missing " + H_TIMESTAMP;
        if (sigHeader == null || sigHeader.isBlank()) return "missing " + H_SIGNATURE;
        long ts;
        try {
            ts = Long.parseLong(tsHeader.trim());
        } catch (NumberFormatException e) {
            return "invalid " + H_TIMESTAMP;
        }
        if (Math.abs(nowEpoch - ts) > maxSkew) {
            return "ts|timestamp out of window";
        }
        String signature = sigHeader.trim();
        if (signature.startsWith("sha256=")) {
            return verifyAlgorithm(ArchiveCryptoService.SHA256, secret, signature,
                    ts, channelCode, method, path, body);
        }
        if (signature.startsWith("sm3=")) {
            return verifyAlgorithm(ArchiveCryptoService.SM3, secret, signature,
                    ts, channelCode, method, path, body);
        }
        if (crypto.acceptsLegacy() && verifyAlgorithm(ArchiveCryptoService.SHA256, secret, signature,
                ts, channelCode, method, path, body) == null) {
            return null;
        }
        return crypto.acceptsSm3() && verifyAlgorithm(ArchiveCryptoService.SM3, secret, signature,
                ts, channelCode, method, path, body) == null ? null : "invalid " + H_SIGNATURE;
    }

    private String verifyAlgorithm(String algorithm, String secret, String signature, long ts,
                                   String channelCode, String method, String path, String body) {
        boolean valid = crypto.verifyHmac(algorithm, secret,
                canonical(ts, channelCode, method, path, body, algorithm), signature);
        return valid ? null : "invalid " + H_SIGNATURE;
    }

    private String canonical(long ts, String channelCode, String method,
                             String path, String body, String algorithm) {
        return ts + "." + (channelCode == null ? "" : channelCode) + "."
                + (method == null ? "" : method.toUpperCase()) + "."
                + (path == null ? "" : stripQuery(stripContextPath(path))) + "."
                + crypto.digestHex(algorithm, (body == null ? "" : body)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String stripQuery(String path) {
        int q = path.indexOf('?');
        return q < 0 ? path : path.substring(0, q);
    }

    private static String stripContextPath(String path) {
        int i = path.indexOf("/api/");
        return i > 0 ? path.substring(i) : path;
    }
}
