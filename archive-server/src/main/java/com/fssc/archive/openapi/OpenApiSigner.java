package com.fssc.archive.openapi;

import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Component;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;

/**
 * 外部开放 API 签名器。
 *
 * <p>签名原文统一为 {@code <ts>.<tenantId>.<资源键>}：凭证入口的资源键是凭证号，
 * 档案入口的资源键是档案号。两条入口共用同一把密钥与同一套时间窗校验。
 */
@Component
public class OpenApiSigner {

    public static final String P_TENANT = "tenantId";
    public static final String P_VOUCHER_NO = "voucherNo";
    public static final String P_ARCHIVE_NO = "archiveNo";
    public static final String P_TS = "ts";
    public static final String P_SIGN = "sign";

    private final ArchiveCryptoService crypto;

    public OpenApiSigner(ArchiveCryptoService crypto) {
        this.crypto = crypto;
    }

    public String sign(String secret, String ts, String tenantId, String voucherNo) {
        return crypto.currentSignaturePrefix() + crypto.currentHmacHex(secret, canonical(ts, tenantId, voucherNo));
    }

    public String verify(String secret, String ts, String sign,
                         String tenantId, String voucherNo, long nowEpoch, long maxSkew) {
        return verifyResource(secret, ts, sign, tenantId, voucherNo, P_VOUCHER_NO, nowEpoch, maxSkew);
    }

    /** 按任意资源键（凭证号／档案号…）验签，签名原文 {@code <ts>.<tenantId>.<resource>}。 */
    public String verifyResource(String secret, String ts, String sign,
                                 String tenantId, String resource, String resourceLabel,
                                 long nowEpoch, long maxSkew) {
        if (ts == null || ts.isBlank()) return "missing " + P_TS;
        if (sign == null || sign.isBlank()) return "missing " + P_SIGN;
        if (tenantId == null || tenantId.isBlank()) return "missing " + P_TENANT;
        if (resource == null || resource.isBlank()) return "missing " + resourceLabel;

        long tsValue;
        try {
            tsValue = Long.parseLong(ts.trim());
        } catch (NumberFormatException e) {
            return "invalid " + P_TS;
        }
        if (Math.abs(nowEpoch - tsValue) > maxSkew) {
            return "ts|timestamp out of window";
        }
        return verifySignature(secret, sign, canonical(ts, tenantId, resource));
    }

    private String verifySignature(String secret, String sign, String canonical) {
        String signature = sign.trim();
        if (signature.startsWith("sha256=")) {
            return crypto.verifyHmac(ArchiveCryptoService.SHA256, secret, canonical, signature)
                    ? null : "invalid " + P_SIGN;
        }
        if (signature.startsWith("sm3=")) {
            return crypto.verifyHmac(ArchiveCryptoService.SM3, secret, canonical, signature)
                    ? null : "invalid " + P_SIGN;
        }
        if (crypto.acceptsLegacy() && crypto.verifyHmac(secret, canonical, signature)) {
            return null;
        }
        return crypto.acceptsSm3() && crypto.verifyHmac(ArchiveCryptoService.SM3, secret, canonical, signature)
                ? null : "invalid " + P_SIGN;
    }

    private static String canonical(String ts, String tenantId, String resource) {
        return (ts == null ? "" : ts.trim()) + "."
                + (tenantId == null ? "" : tenantId.trim()) + "."
                + (resource == null ? "" : resource.trim());
    }

    public String signRaw(String secret, String ts, String tenantId, String voucherNo) {
        String signed = sign(secret, ts, tenantId, voucherNo);
        return signed.substring(signed.indexOf('=') + 1);
    }
}
