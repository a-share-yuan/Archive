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
import com.fssc.archive.voucher.dto.ArchiveTraceVO;
import com.fssc.archive.voucher.service.VoucherTraceService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 外部系统按档案号调用档案的开放入口。
 *
 * <p>与 {@link OpenVoucherController}（凭证号入口）互补：审计 / 税务 / 业务门户手上常只有档案号，
 * 需要直接回看该卷的卷内件与电子附件。提供两个 HMAC 签名的 URL：
 * <ul>
 *   <li>{@code GET /api/open/archive/trace} —— 服务端集成：返回卷级信息 + 卷内件 + 凭证号集合 + 附件；</li>
 *   <li>{@code GET /api/open/archive/view} —— 人工点击：签发短期只读 Token 后 302 跳到档案库页并带入档案号。</li>
 * </ul>
 *
 * <p><b>鉴权</b>：{@code sign = HMAC-SHA256(secret, "<ts>.<tenantId>.<archiveNo>")}，
 * ts 5 分钟内有效；密钥未配置时全部 503（fail-closed）。租户来自已验签的 query 参数。
 */
@Slf4j
@RestController
@RequestMapping("/api/open/archive")
@RequiredArgsConstructor
public class OpenArchiveController {

    private final OpenApiProperties props;
    private final OpenApiSigner signer;
    private final VoucherTraceService voucherTraceService;
    private final ArchiveTokenService tokenService;

    /** 只读权限：审计/外部系统看电子档案与卷内目录，拿不到档案室管理权。 */
    private static final Set<String> READ_ONLY_PERMS = Set.of("compliance:archive:list");
    /** 功能码：只读查询不受档案功能开关干扰。 */
    private static final Set<String> FEATURES = Set.of("FSSC_ARCHIVE");

    /**
     * 服务端集成用：按档案号拿卷内目录 JSON。
     *
     * <pre>
     * GET /api/open/archive/trace?tenantId=1&amp;archiveNo=00-01-2026-30Y-0002&amp;ts=...&amp;sign=sha256=...
     * </pre>
     */
    @GetMapping("/trace")
    public ResponseEntity<?> trace(@RequestParam String tenantId,
                                   @RequestParam String archiveNo,
                                   @RequestParam String ts,
                                   @RequestParam String sign,
                                   HttpServletRequest request) {
        ResponseEntity<?> authError = authenticate(tenantId, archiveNo, ts, sign);
        if (authError != null) {
            OpenApiCallerLog.record(log, "archive/trace", request, tenantId, archiveNo,
                    "AUTH_FAIL:" + authError.getStatusCode().value());
            return authError;
        }

        final ArchiveTraceVO[] holder = new ArchiveTraceVO[1];
        try {
            TenantContext.callAs(Long.valueOf(tenantId.trim()), () ->
                    holder[0] = voucherTraceService.traceByArchiveNo(archiveNo.trim()));
        } catch (NumberFormatException e) {
            OpenApiCallerLog.record(log, "archive/trace", request, tenantId, archiveNo, "BAD_TENANT");
            return ResponseEntity.badRequest().body(error(400, "tenantId 必须是数字"));
        } catch (Exception e) {
            OpenApiCallerLog.record(log, "archive/trace", request, tenantId, archiveNo, "ERROR");
            log.error("[open-api] 档案调阅异常 tenantId={} archiveNo={}", tenantId, archiveNo, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error(500, "档案调阅失败"));
        }
        if (holder[0] == null) {
            OpenApiCallerLog.record(log, "archive/trace", request, tenantId, archiveNo, "NOT_FOUND");
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(404, "档案不存在：" + archiveNo));
        }
        OpenApiCallerLog.record(log, "archive/trace", request, tenantId, archiveNo, "OK");
        return ResponseEntity.ok(holder[0]);
    }

    /**
     * 人工点击用：验签后签发短期只读 Token，302 跳转到档案库页并自动带入档案号。
     *
     * <pre>
     *   {frontendBaseUrl}/#/archive/library?token=...&amp;keyword=&lt;archiveNo&gt;
     * </pre>
     */
    @GetMapping("/view")
    public void view(@RequestParam String tenantId,
                     @RequestParam String archiveNo,
                     @RequestParam String ts,
                     @RequestParam String sign,
                     HttpServletRequest request,
                     HttpServletResponse response) throws java.io.IOException {
        ResponseEntity<?> authError = authenticate(tenantId, archiveNo, ts, sign);
        if (authError != null) {
            OpenApiCallerLog.record(log, "archive/view", request, tenantId, archiveNo,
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
        String encNo = URLEncoder.encode(archiveNo.trim(), StandardCharsets.UTF_8);
        String base = props.getFrontendBaseUrl();
        if (base != null && base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String target = base + "/#/archive/library?token=" + encToken + "&keyword=" + encNo;
        OpenApiCallerLog.record(log, "archive/view", request, tenantId, archiveNo, "OK");
        response.sendRedirect(target);
    }

    /** 统一验签 + 密钥 fail-closed 检查。 */
    private ResponseEntity<?> authenticate(String tenantId, String archiveNo, String ts, String sign) {
        if (props.getSecret() == null || props.getSecret().isBlank()) {
            log.error("[open-api] 未配置 archive.open-api.secret，拒绝所有外部档案调用");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(error(503, "开放接口未配置密钥，请联系管理员"));
        }
        String reason = signer.verifyResource(props.getSecret(), ts, sign, tenantId, archiveNo,
                OpenApiSigner.P_ARCHIVE_NO, Instant.now().getEpochSecond(), props.getTimestampToleranceSeconds());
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

    /** view 端点的错误响应序列化（与凭证入口同口径）。 */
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
