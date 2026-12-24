package com.fssc.archive.openapi;

import org.slf4j.Logger;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 开放接口调用方身份留痕。
 *
 * <p>外部系统经 HMAC 签名调用 {@code /api/open/**}，签名只证明"持有密钥"，
 * 出事后仍要能回答"谁、从哪、查了哪条"。这里统一输出一行结构化日志：
 * 租户、可选调用方应用标识（请求头 {@code X-App-Id}）、来源 IP、User-Agent、
 * 资源键与结果。不落库、不新建表——开放接口是低频受控调用，日志足以取证。
 *
 * <p>资源键可能由外部传入，统一清洗控制字符并截断，避免日志注入。
 */
final class OpenApiCallerLog {

    private static final int MAX_APP_ID = 64;
    private static final int MAX_UA = 200;
    private static final int MAX_RESOURCE = 200;

    private OpenApiCallerLog() {
    }

    static void record(Logger log, String endpoint, HttpServletRequest request,
                       String tenantId, String resource, String result) {
        log.info("[open-api] endpoint={} tenantId={} appId={} ip={} ua=\"{}\" resource=\"{}\" result={}",
                endpoint,
                clean(tenantId, MAX_APP_ID),
                clean(request == null ? null : request.getHeader("X-App-Id"), MAX_APP_ID),
                clientIp(request),
                clean(request == null ? null : request.getHeader("User-Agent"), MAX_UA),
                clean(resource, MAX_RESOURCE),
                result);
    }

    /** 优先取反向代理传下来的真实来源，无代理时退回直连地址。 */
    private static String clientIp(HttpServletRequest request) {
        if (request == null) return "-";
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            String first = (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
            if (!first.isEmpty()) return clean(first, 64);
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) return clean(realIp, 64);
        return clean(request.getRemoteAddr(), 64);
    }

    private static String clean(String value, int max) {
        if (value == null) return "-";
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length() && sb.length() < max; i++) {
            char c = value.charAt(i);
            if (c >= 0x20 && c != 0x7f) sb.append(c);
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }
}
