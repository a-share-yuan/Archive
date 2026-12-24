package com.fssc.archive.auth.oidc;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.auth.ArchiveAuthProperties;
import com.fssc.archive.auth.AuthException;
import com.fssc.archive.auth.dto.LoginResponse;
import com.fssc.archive.common.core.Result;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth/oidc")
@RequiredArgsConstructor
public class OidcAuthController {

    private static final String STATE_COOKIE = "archive_oidc_state";

    private final OidcProperties properties;
    private final ArchiveAuthProperties authProperties;
    private final OidcClientService clientService;
    private final OidcAuthService authService;
    private final OidcLoginSessionStore sessionStore;

    @GetMapping("/config")
    public Result<Map<String, Object>> config() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", properties.isEnabled());
        data.put("localLoginEnabled", authProperties.isLocalLoginEnabled());
        return Result.success(data);
    }

    public ResponseEntity<Void> login() {
        return authorizationResponse(clientService.createAuthorizationRequest());
    }

    @GetMapping("/login")
    public ResponseEntity<Void> login(@RequestParam(required = false) String redirect) {
        return authorizationResponse(clientService.createAuthorizationRequest(safeReturnPath(redirect)));
    }

    private ResponseEntity<Void> authorizationResponse(OidcClientService.AuthorizationRequest request) {
        ResponseCookie cookie = ResponseCookie.from(STATE_COOKIE, request.state())
                .httpOnly(true)
                .secure(properties.isSecureCookies())
                .sameSite("Lax")
                .maxAge(Duration.ofSeconds(properties.getLoginTtlSeconds()))
                .path("/")
                .build();
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(request.url()))
                .header("Set-Cookie", cookie.toString())
                .build();
    }

    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
                                         @RequestParam String state,
                                         @RequestParam(required = false) String error,
                                         HttpServletRequest http) {
        validateStateCookie(state, http);
        if (error != null && !error.isBlank()) {
            String returnPath = sessionStore.consume(state).returnPath();
            return redirect(loginPath("oidc=error", returnPath), true);
        }
        OidcClientService.CodeExchange exchange = clientService.exchangeCode(code, state);
        LoginResponse login = authService.login(exchange.claims(), clientIp(http));
        return redirect(loginPath("token=" + URLEncoder.encode(login.getToken(), StandardCharsets.UTF_8),
                exchange.returnPath()), true);
    }

    private static String loginPath(String query, String returnPath) {
        String path = "/#/login?" + query;
        String safePath = safeReturnPath(returnPath);
        return safePath.isEmpty() ? path : path + "&redirect=" + URLEncoder.encode(safePath, StandardCharsets.UTF_8);
    }

    private static String safeReturnPath(String value) {
        if (value == null || value.isBlank() || value.length() > 2048) return "";
        String path = value.trim();
        if (!path.startsWith("/") || path.startsWith("//") || path.contains("\\") || path.contains("#")
                || path.chars().anyMatch(character -> character < 0x20 || character == 0x7f)) return "";
        String pathname = path.split("[?#]", 2)[0];
        return pathname.equals("/login") || pathname.startsWith("/login/") ? "" : path;
    }

    private void validateStateCookie(String state, HttpServletRequest http) {
        String expected = null;
        Cookie[] cookies = http.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (STATE_COOKIE.equals(cookie.getName())) expected = cookie.getValue();
            }
        }
        if (expected == null || state == null
                || !java.security.MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
            throw new AuthException("OIDC state 与登录会话不匹配");
        }
    }

    private ResponseEntity<Void> redirect(String path, boolean clearState) {
        String base = properties.getFrontendBaseUrl().replaceAll("/+$", "");
        ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from(STATE_COOKIE, "")
                .httpOnly(true)
                .secure(properties.isSecureCookies())
                .sameSite("Lax")
                .path("/");
        if (clearState) cookie.maxAge(0);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(base + path))
                .header("Set-Cookie", cookie.build().toString())
                .build();
    }

    private static String clientIp(HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        return forwarded == null || forwarded.isBlank()
                ? http.getRemoteAddr() : forwarded.split(",")[0].trim();
    }
}
