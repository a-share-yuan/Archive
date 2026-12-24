package com.fssc.archive.auth.oidc;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.fssc.archive.auth.AuthException;

@Component
public class OidcLoginSessionStore {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final Map<String, LoginSession> sessions = new ConcurrentHashMap<>();

    public LoginSession create(int ttlSeconds) {
        return create(ttlSeconds, "");
    }

    public LoginSession create(int ttlSeconds, String returnPath) {
        purgeExpired();
        String state = randomToken();
        LoginSession session = new LoginSession(state, randomToken(), randomToken(),
                Instant.now().plusSeconds(Math.max(60, ttlSeconds)), returnPath == null ? "" : returnPath);
        sessions.put(state, session);
        return session;
    }

    public LoginSession consume(String state) {
        if (state == null || state.isBlank()) throw new AuthException("OIDC state 缺失");
        LoginSession session = sessions.remove(state);
        if (session == null || session.expiresAt().isBefore(Instant.now())) {
            throw new AuthException("OIDC 登录会话无效或已过期");
        }
        return session;
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        sessions.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record LoginSession(String state, String nonce, String codeVerifier, Instant expiresAt,
                               String returnPath) {}
}
