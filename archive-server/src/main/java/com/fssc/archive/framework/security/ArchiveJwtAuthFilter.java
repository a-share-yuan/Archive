package com.fssc.archive.framework.security;

import java.io.IOException;
import java.util.List;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 认证过滤器 —— 独立档案系统的身份防线（Order = 1，最先执行）。
 *
 * <pre>
 *   1. 放行白名单（健康检查、文件下载、登录入口）。
 *   2. 从 Authorization: Bearer &lt;token&gt; 取 Token，验签后还原 LoginUser。
 *      —— tenantId 只来自已验签的 Token，绝不读请求头（防伪造租户）。
 *   3. 写入 UserContext + TenantContext（租户上下文贯穿整请求）。
 * </pre>
 *
 * <p><b>与会计系统共享密钥</b>：审计/人员在会计系统登录后，
 * 带同一 Token 访问档案系统可直接通过，实现单点登录。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class ArchiveJwtAuthFilter extends OncePerRequestFilter {

    private final ArchiveTokenService tokenService;
    private final ObjectMapper objectMapper;

    private static final AntPathMatcher M = new AntPathMatcher();

    private static final List<String> WHITE_LIST = List.of(
            "/api/health",
            "/api/health/bridge",     // 桥接通道自检：只回显配置状态，不返回业务数据
            "/actuator/health",
            "/actuator/health/**",
            "/actuator/info",
            "/api/auth/**",
            // 文件下载：凭一次性令牌访问（token 即身份），不能要求 Authorization 头
            "/api/tenant/archive/file/download",
            // 外部业务系统入站推送：仅这两个端点走 HMAC 通道签名，不走 JWT 登录态。
            // 精确列出而非 /api/inbound/** 通配——管理端点（submission/page、sign-test）
            // 必须保留 JWT 鉴权，不能被白名单误放行（尽管 @RequiresPerm 切面也会兜底拦截）。
            "/api/inbound/submission",
            "/api/inbound/submission/*",           // 幂等重推（PUT）
            "/api/inbound/submission/*/receipt",   // 回执查询（GET）
            "/api/inbound/einvoice",               // 数电票XML入站（HMAC通道签名）
            "/api/inbound/standard-voucher",       // 电子凭证会计数据标准入站（HMAC通道签名）
            "/api/inbound/flow-result",            // FSSC 流程终审结果回调（HMAC 桥接密钥验签）
            // 外部系统按凭证号调用档案：HMAC 签名鉴权，不走 JWT 登录态。
            "/api/open/voucher/trace",             // 服务端集成（返回穿透JSON）
            "/api/open/voucher/view",              // 人工点击（签只读Token后跳前端）
            // 外部系统按档案号调用档案：同一 HMAC 通道，另配档案号作为资源键。
            "/api/open/archive/trace",             // 服务端集成（返回卷内目录JSON）
            "/api/open/archive/view",              // 人工点击（签只读Token后跳档案库页）
            "/error",
            "/favicon.ico");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        try {
            if (isWhitelisted(uri)) {
                // 白名单路径仍尝试解析 Token（登录后的 profile 类接口要拿登录态）
                String wlToken = resolveToken(request);
                if (wlToken != null) {
                    try {
                        applyUser(tokenService.parseToken(wlToken));
                    } catch (Exception ignored) {
                        UserContext.clear();
                        TenantContext.clear();
                    }
                }
                chain.doFilter(request, response);
                return;
            }

            String token = resolveToken(request);
            if (token == null) {
                throw new BizException(ErrorCode.UNAUTHORIZED, "缺少认证 Token");
            }
            LoginUser user;
            try {
                user = tokenService.parseToken(token);
            } catch (RuntimeException ex) {
                throw new BizException(ErrorCode.UNAUTHORIZED, "认证 Token 无效或已过期");
            }
            applyUser(user);
            chain.doFilter(request, response);
        } catch (BizException ex) {
            writeError(response, ex.getCode(), ex.getMessage());
        } catch (Exception ex) {
            writeError(response, ErrorCode.SYSTEM_ERROR.getCode(), "系统异常：" + ex.getMessage());
        } finally {
            UserContext.clear();
            TenantContext.clear();
        }
    }

    private void applyUser(LoginUser user) {
        UserContext.set(user);
        TenantContext.set(user.getTenantId());
    }

    private boolean isWhitelisted(String uri) {
        return WHITE_LIST.stream().anyMatch(p -> M.match(p, uri));
    }

    private String resolveToken(HttpServletRequest request) {
        String h = request.getHeader("Authorization");
        if (h != null && h.startsWith("Bearer ")) {
            return h.substring(7).trim();
        }
        return null;
    }

    private void writeError(HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), Result.fail(code, message));
    }
}
