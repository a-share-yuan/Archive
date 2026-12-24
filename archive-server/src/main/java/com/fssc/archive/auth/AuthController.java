package com.fssc.archive.auth;

import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.*;

import com.fssc.archive.auth.dto.LoginRequest;
import com.fssc.archive.auth.dto.LoginResponse;
import com.fssc.archive.auth.entity.SysUser;
import com.fssc.archive.auth.entity.SysLoginLog;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.ArchiveTokenService;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;

import lombok.RequiredArgsConstructor;

/**
 * 登录认证控制器（照搬 BCP AuthController，去 portal/portalType）。
 *
 * <pre>
 * GET  /api/auth/captcha       → 图形验证码（base64）
 * POST /api/auth/login         → 登录（用户名/口令/验证码）
 * POST /api/auth/logout        → 登出（前端丢 Token 即可，服务端记日志）
 * GET  /api/auth/me            → 当前用户信息
 * POST /api/auth/change-password → 修改本人口令
 * </pre>
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final ArchiveAuthService authService;
    private final ArchiveCaptchaService captchaService;
    private final ArchiveTokenService tokenService;
    private final SecurityConfigService config;
    private final ArchiveAuthProperties authProperties;

    @GetMapping("/captcha")
    public Result<Map<String, Object>> captcha() {
        ArchiveCaptchaService.GeneratedCaptcha c = captchaService.generate();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("captchaId", c.getCaptchaId());
        m.put("image", c.getImageDataUrl());
        if (c.getDebugCode() != null) m.put("debugCode", c.getDebugCode());
        return Result.success(m);
    }

    @PostMapping("/login")
    public Result<LoginResponse> login(@RequestBody @Valid LoginRequest req, HttpServletRequest http) {
        if (!authProperties.isLocalLoginEnabled()) {
            throw new BizException(ErrorCode.FORBIDDEN, "本地应急登录已关闭，请使用统一登录");
        }
        // 1) 验证码（配置开启时，一次性消费）
        if (config.getBool(SecurityConfigService.KEY_CAPTCHA, true)
                && !captchaService.validate(req.getCaptchaId(), req.getCaptchaCode())) {
            authService.log(req.getUsername(), clientIp(http), SysLoginLog.RESULT_FAILURE, "验证码错误或已过期");
            throw new AuthException("验证码错误或已过期");
        }
        // 2) 锁定前置检查（不消耗认证尝试）
        SysUser preloaded = authService.findByUsername(req.getUsername());
        if (preloaded != null && authService.isLocked(preloaded)) {
            authService.log(req.getUsername(), clientIp(http), SysLoginLog.RESULT_FAILURE, "账号锁定中");
            throw new AuthException("账号已锁定（连续口令错误），请稍后重试或联系管理员解锁");
        }
        // 3) 口令校验
        SysUser user = authService.authenticate(req.getUsername(), req.getPassword());
        if (user == null) {
            boolean lockedNow = false;
            if (preloaded != null) {
                try { lockedNow = authService.recordFailure(preloaded); }
                catch (RuntimeException e) { org.slf4j.LoggerFactory.getLogger(AuthController.class).warn("锁定计数失败: {}", e.getMessage()); }
            }
            String msg = lockedNow
                    ? "连续口令错误次数达到上限，账号已锁定 " + config.getInt(SecurityConfigService.KEY_LOCK_MINUTES, 30) + " 分钟"
                    : "用户名或密码错误";
            authService.log(req.getUsername(), clientIp(http), SysLoginLog.RESULT_FAILURE,
                    lockedNow ? "连续失败触发锁定" : "用户名或密码错误");
            throw new AuthException(msg);
        }
        // 4) 成功：清零、签发
        authService.recordSuccess(user);
        LoginUser loginUser = authService.buildLoginUser(user);
        String token = tokenService.createToken(loginUser);
        authService.recordLogin(user.getId());
        authService.log(user.getUsername(), clientIp(http), SysLoginLog.RESULT_SUCCESS, null);
        return Result.success(new LoginResponse(token, authService.buildUserInfo(user)));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest http) {
        LoginUser user = UserContext.get();
        if (user != null) {
            authService.log(user.getUsername(), clientIp(http), SysLoginLog.RESULT_SUCCESS, "登出");
        }
        return Result.success();
    }

    @GetMapping("/me")
    public Result<LoginResponse.UserInfo> me() {
        LoginUser user = UserContext.get();
        if (user == null) throw new AuthException("未登录或登录已过期");
        SysUser u = authService.findByUsername(user.getUsername());
        if (u == null) throw new AuthException("用户不存在");
        return Result.success(authService.buildUserInfo(u));
    }

    @PostMapping("/change-password")
    public Result<Void> changePassword(@RequestBody Map<String, String> body) {
        LoginUser user = UserContext.get();
        if (user == null) throw new AuthException("未登录或登录已过期");
        String oldPwd = body.get("oldPassword");
        String newPwd = body.get("newPassword");
        authService.changePassword(user.getUserId(), oldPwd, newPwd);
        return Result.success();
    }

    private static String clientIp(HttpServletRequest http) {
        if (http == null) return null;
        String xff = http.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return http.getRemoteAddr();
    }
}
