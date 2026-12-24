package com.fssc.archive.openapi;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.enums.SubjectType;
import com.fssc.archive.framework.security.ArchiveTokenService;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.voucher.dto.VoucherTraceVO;
import com.fssc.archive.voucher.service.VoucherTraceService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 外部系统按凭证号调用档案的开放入口。
 *
 * <p><b>解决什么问题</b>：其它业务系统（报销 / 应付 / 审计门户）想按凭证看档案，
 * 原本必须先登录档案系统拿 JWT。本控制器提供两个 HMAC 签名的 URL，调用方<b>只需凭证号</b>：
 * <ul>
 *   <li>{@code GET /api/open/voucher/trace} —— 服务端集成：返回穿透 JSON（凭证→原始凭证→档案号/货架号）；</li>
 *   <li>{@code GET /api/open/voucher/view} —— 人工点击：签发短期只读 Token 后 302 跳到前端穿透页。</li>
 * </ul>
 *
 * <p><b>鉴权</b>：{@code sign = HMAC-SHA256(secret, "<ts>.<tenantId>.<voucherNo>")}，
 * ts 5 分钟内有效；密钥未配置时全部 503（fail-closed）。租户来自已验签的 query 参数，
 * 与 JWT 的 tenant 声明等价——"验签通过后才可信"，不违反租户隔离铁律。
 */
@Slf4j
@RestController
@RequestMapping("/api/open/voucher")
@RequiredArgsConstructor
public class OpenVoucherController {

    private final OpenApiProperties props;
    private final OpenApiSigner signer;
    private final VoucherTraceService voucherTraceService;
    private final ArchiveTokenService tokenService;

    /** 只读权限：审计/外部系统看电子凭证与档案，拿不到档案室管理权。 */
    private static final Set<String> READ_ONLY_PERMS = Set.of("compliance:archive:list");
    /** 功能码：绕过 @RequiresFeature 对只读查询的干扰（档案功能本身即已开通）。 */
    private static final Set<String> FEATURES = Set.of("FSSC_ARCHIVE");

    /**
     * 服务端集成用：按凭证号拿穿透 JSON。
     *
     * <p>返回体为裸对象（不套 Result），外部系统用任意 HTTP 客户端一行拿到：
     * <pre>
     * GET /api/open/voucher/trace?tenantId=1&amp;voucherNo=记-2026-001&amp;ts=...&amp;sign=sha256=...
     * </pre>
     */
    @GetMapping("/trace")
    public ResponseEntity<?> trace(@RequestParam String tenantId,
                                   @RequestParam String voucherNo,
                                   @RequestParam String ts,
                                   @RequestParam String sign,
                                   HttpServletRequest request) {
        ResponseEntity<?> authError = authenticate(tenantId, voucherNo, ts, sign);
        if (authError != null) {
            OpenApiCallerLog.record(log, "voucher/trace", request, tenantId, voucherNo,
                    "AUTH_FAIL:" + authError.getStatusCode().value());
            return authError;
        }

        final VoucherTraceVO[] holder = new VoucherTraceVO[1];
        try {
            TenantContext.callAs(Long.valueOf(tenantId.trim()), () ->
                    holder[0] = voucherTraceService.traceByVoucherNo(voucherNo.trim()));
        } catch (NumberFormatException e) {
            OpenApiCallerLog.record(log, "voucher/trace", request, tenantId, voucherNo, "BAD_TENANT");
            return ResponseEntity.badRequest().body(error(400, "tenantId 必须是数字"));
        } catch (Exception e) {
            OpenApiCallerLog.record(log, "voucher/trace", request, tenantId, voucherNo, "ERROR");
            log.error("[open-api] 凭证穿透异常 tenantId={} voucherNo={}", tenantId, voucherNo, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error(500, "穿透查询失败"));
        }
        if (holder[0] == null) {
            OpenApiCallerLog.record(log, "voucher/trace", request, tenantId, voucherNo, "NOT_FOUND");
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(404, "凭证不存在：" + voucherNo));
        }
        OpenApiCallerLog.record(log, "voucher/trace", request, tenantId, voucherNo, "OK");
        return ResponseEntity.ok(holder[0]);
    }

    /**
     * 人工点击用：验签后签发短期只读 Token，302 跳转到前端穿透页并自动带入凭证号。
     *
     * <p>前端 Login.vue 支持 {@code ?token=} 落地；这里再带 {@code voucherNo}，
     * 穿透页可直接预填/定位。跳转地址：
     * <pre>
     *   {frontendBaseUrl}/#/voucher/trace?token=...&amp;voucherNo=...
     * </pre>
     */
    @GetMapping("/view")
    public void view(@RequestParam String tenantId,
                     @RequestParam String voucherNo,
                     @RequestParam String ts,
                     @RequestParam String sign,
                     HttpServletRequest request,
                     HttpServletResponse response) throws java.io.IOException {
        ResponseEntity<?> authError = authenticate(tenantId, voucherNo, ts, sign);
        if (authError != null) {
            OpenApiCallerLog.record(log, "voucher/view", request, tenantId, voucherNo,
                    "AUTH_FAIL:" + authError.getStatusCode().value());
            response.setStatus(authError.getStatusCode().value());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapperSafe(authError.getBody()));
            return;
        }

        LoginUser user = new LoginUser();
        user.setUserId(0L);
        user.setTenantId(Long.valueOf(tenantId.trim()));
        user.setUsername("open-api");
        user.setRealName("外部系统只读");
        user.setSubjectType(SubjectType.TENANT);
        user.setPerms(READ_ONLY_PERMS);
        user.setFeatures(FEATURES);
        user.setDataScope(0);
        user.setCompanyId(null);
        String token = tokenService.createToken(user);

        String encToken = URLEncoder.encode(token, StandardCharsets.UTF_8);
        String encNo = URLEncoder.encode(voucherNo.trim(), StandardCharsets.UTF_8);
        String base = props.getFrontendBaseUrl();
        if (base != null && base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String target = base + "/#/voucher/trace?token=" + encToken + "&voucherNo=" + encNo;
        OpenApiCallerLog.record(log, "voucher/view", request, tenantId, voucherNo, "OK");
        response.sendRedirect(target);
    }

    /**
     * 统一验签 + 密钥 fail-closed 检查。
     *
     * @return null=通过；否则为待返回的失败响应
     */
    private ResponseEntity<?> authenticate(String tenantId, String voucherNo, String ts, String sign) {
        if (props.getSecret() == null || props.getSecret().isBlank()) {
            log.error("[open-api] 未配置 archive.open-api.secret，拒绝所有外部凭证调用");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(error(503, "开放接口未配置密钥，请联系管理员"));
        }
        String reason = signer.verify(props.getSecret(), ts, sign, tenantId, voucherNo,
                Instant.now().getEpochSecond(), props.getTimestampToleranceSeconds());
        if (reason == null) return null;
        boolean windowError = reason.startsWith("ts|");
        String msg = windowError ? "签名已过期，请重新生成URL" : "签名校验失败：" + reason;
        return ResponseEntity.status(windowError ? HttpStatus.BAD_REQUEST : HttpStatus.UNAUTHORIZED)
                .body(error(windowError ? 400 : 401, msg));
    }

    private static Map<String, Object> error(int code, String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("success", false);
        m.put("code", code);
        m.put("msg", msg);
        return m;
    }

    /** view 端点的错误响应序列化（避免额外注入 ObjectMapper 依赖）。 */
    private static String objectMapperSafe(Object body) {
        if (body instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(e.getKey()).append("\":");
                Object v = e.getValue();
                if (v instanceof Number) sb.append(v);
                else sb.append('"').append(String.valueOf(v).replace("\"", "\\\"")).append('"');
            }
            return sb.append('}').toString();
        }
        return "{\"success\":false,\"code\":500,\"msg\":\"未知错误\"}";
    }
}
