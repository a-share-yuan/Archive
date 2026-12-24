package com.fssc.archive.integration;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;

/**
 * 档案桥接签名器，签名原文为 {@code <ts>.<tenantId>|<method>|<path>.<body>}。
 * 盐值分隔符必须是 {@code '|'}（与 FSSC {@code ArchiveBridgeGuard.saltOf()} 对齐）；
 * path 不含查询串，body 必须与最终发送的请求体逐字一致。
 */
@Component
public class ArchiveBridgeSigner {

    public static final String HEADER_TENANT = "X-Archive-Tenant";
    public static final String HEADER_TIMESTAMP = "X-Archive-Timestamp";
    public static final String HEADER_SIGNATURE = "X-Archive-Signature";

    private final ArchiveCryptoService crypto;

    public ArchiveBridgeSigner(ArchiveCryptoService crypto) {
        this.crypto = crypto;
    }

    public String sign(String secret, long ts, Long tenantId, String method, String path, String body) {
        // 盐值分隔符必须是 '|'：FSSC 侧 ArchiveBridgeGuard.saltOf() 用的是
        // tenantId|method|path，再套 HmacSignatures 的 "<ts>.<salt>.<body>"。
        // 历史上这里写成全是 '.'，与对端实际实现不一致，导致所有桥接调用 401。
        String salt = tenantId + "|" + (method == null ? "" : method) + "|" + pathOnly(path);
        String canonical = ts + "." + salt + "." + (body == null ? "" : body);
        return crypto.currentSignaturePrefix() + crypto.currentHmacHex(secret, canonical);
    }

    public Map<String, String> headers(String secret, Long tenantId, String method, String path, String body) {
        long ts = System.currentTimeMillis() / 1000;
        Map<String, String> h = new LinkedHashMap<>();
        h.put(HEADER_TENANT, String.valueOf(tenantId));
        h.put(HEADER_TIMESTAMP, String.valueOf(ts));
        h.put(HEADER_SIGNATURE, sign(secret, ts, tenantId, method, path, body));
        return h;
    }

    public static boolean hasSecret(String secret) {
        return secret != null && secret.getBytes(StandardCharsets.UTF_8).length >= 32;
    }

    private static String pathOnly(String path) {
        if (path == null) {
            return "";
        }
        int q = path.indexOf('?');
        return q >= 0 ? path.substring(0, q) : path;
    }
}
