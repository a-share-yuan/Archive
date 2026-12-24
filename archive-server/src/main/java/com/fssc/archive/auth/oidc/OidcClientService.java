package com.fssc.archive.auth.oidc;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.auth.AuthException;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

@Service
public class OidcClientService {

    private static final Logger log = LoggerFactory.getLogger(OidcClientService.class);
    private static final String CHALLENGE_METHOD = "S256";
    private static final Duration JWKS_CACHE_TTL = Duration.ofMinutes(10);

    private final OidcProperties properties;
    private final ObjectMapper objectMapper;
    private final OidcLoginSessionStore sessionStore;
    private final HttpClient httpClient;
    private final Map<String, CachedJwks> jwksCache = new ConcurrentHashMap<>();

    @Autowired
    public OidcClientService(OidcProperties properties, ObjectMapper objectMapper,
                             OidcLoginSessionStore sessionStore) {
        this(properties, objectMapper, sessionStore, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.getConnectTimeoutSeconds()))
                .build());
    }

    OidcClientService(OidcProperties properties, ObjectMapper objectMapper,
                      OidcLoginSessionStore sessionStore, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.sessionStore = sessionStore;
        this.httpClient = httpClient;
    }

    public AuthorizationRequest createAuthorizationRequest() {
        return createAuthorizationRequest("");
    }

    public AuthorizationRequest createAuthorizationRequest(String returnPath) {
        ensureEnabled();
        OidcLoginSessionStore.LoginSession session = sessionStore.create(properties.getLoginTtlSeconds(), returnPath);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                sha256(session.codeVerifier().getBytes(StandardCharsets.US_ASCII)));
        String query = new StringJoiner("&")
                .add("response_type=code")
                .add("client_id=" + encode(properties.getClientId()))
                .add("redirect_uri=" + encode(properties.getRedirectUri()))
                .add("scope=" + encode(properties.getScopes()))
                .add("state=" + encode(session.state()))
                .add("nonce=" + encode(session.nonce()))
                .add("code_challenge=" + encode(challenge))
                .add("code_challenge_method=" + CHALLENGE_METHOD)
                .toString();
        return new AuthorizationRequest(withQuery(properties.getAuthorizationEndpoint(), query), session.state());
    }

    public CodeExchange exchangeCode(String code, String state) {
        ensureEnabled();
        if (code == null || code.isBlank()) throw new AuthException("OIDC 授权码缺失");
        OidcLoginSessionStore.LoginSession session = sessionStore.consume(state);
        String form = new StringJoiner("&")
                .add("grant_type=authorization_code")
                .add("code=" + encode(code))
                .add("client_id=" + encode(properties.getClientId()))
                .add("client_secret=" + encode(properties.getClientSecret()))
                .add("redirect_uri=" + encode(properties.getRedirectUri()))
                .add("code_verifier=" + encode(session.codeVerifier()))
                .toString();
        JsonNode response = postForm(properties.getTokenEndpoint(), form);
        String idToken = response.path("id_token").asText("");
        if (idToken.isBlank()) throw new AuthException("OIDC 令牌端点未返回 ID Token");
        return new CodeExchange(verifyIdToken(idToken, session.nonce()), session.returnPath());
    }

    Claims verifyIdToken(String idToken, String expectedNonce) {
        try {
            String[] parts = idToken.split("\\.");
            if (parts.length != 3) throw new AuthException("OIDC ID Token 格式错误");
            JsonNode header = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
            if (!"RS256".equals(header.path("alg").asText())) throw new AuthException("OIDC 仅接受 RS256 签名");
            String keyId = header.path("kid").asText("");
            if (keyId.isBlank()) throw new AuthException("OIDC ID Token 缺少 kid");
            PublicKey key = resolveKey(keyId);
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(properties.getIssuer())
                    .requireAudience(properties.getClientId())
                    .build()
                    .parseSignedClaims(idToken)
                    .getPayload();
            if (!expectedNonce.equals(claims.get("nonce", String.class))) {
                throw new AuthException("OIDC nonce 校验失败");
            }
            if (claims.getSubject() == null || claims.getSubject().isBlank()) {
                throw new AuthException("OIDC ID Token 缺少 sub");
            }
            return claims;
        } catch (AuthException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("OIDC ID Token 校验失败: {}", ex.getClass().getSimpleName());
            throw new AuthException("OIDC ID Token 无效或已过期");
        }
    }

    private PublicKey resolveKey(String keyId) {
        CachedJwks cached = jwksCache.get(properties.getJwksUri());
        PublicKey key = cached == null || cached.expiresAt().isBefore(Instant.now())
                ? null : cached.keys().get(keyId);
        if (key == null) {
            cached = fetchJwks();
            key = cached.keys().get(keyId);
        }
        if (key == null) throw new AuthException("OIDC JWKS 未找到匹配签名密钥");
        return key;
    }

    private CachedJwks fetchJwks() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getJwksUri()))
                    .timeout(Duration.ofSeconds(properties.getReadTimeoutSeconds()))
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new AuthException("OIDC JWKS 获取失败");
            JsonNode keys = objectMapper.readTree(response.body()).path("keys");
            if (!keys.isArray()) throw new AuthException("OIDC JWKS 格式错误");
            Map<String, PublicKey> parsed = new HashMap<>();
            KeyFactory factory = KeyFactory.getInstance("RSA");
            for (JsonNode jwk : keys) {
                if (!"RSA".equals(jwk.path("kty").asText())) continue;
                if (jwk.hasNonNull("use") && !"sig".equals(jwk.path("use").asText())) continue;
                if (jwk.hasNonNull("alg") && !"RS256".equals(jwk.path("alg").asText())) continue;
                String kid = jwk.path("kid").asText("");
                String n = jwk.path("n").asText("");
                String e = jwk.path("e").asText("");
                if (kid.isBlank() || n.isBlank() || e.isBlank()) continue;
                RSAPublicKeySpec spec = new RSAPublicKeySpec(
                        new java.math.BigInteger(1, Base64.getUrlDecoder().decode(n)),
                        new java.math.BigInteger(1, Base64.getUrlDecoder().decode(e)));
                parsed.put(kid, factory.generatePublic(spec));
            }
            CachedJwks cached = new CachedJwks(Map.copyOf(parsed), Instant.now().plus(JWKS_CACHE_TTL));
            jwksCache.put(properties.getJwksUri(), cached);
            return cached;
        } catch (AuthException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("OIDC JWKS 获取失败: {}", ex.getClass().getSimpleName());
            throw new AuthException("OIDC JWKS 获取失败");
        }
    }

    private JsonNode postForm(String endpoint, String form) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(properties.getReadTimeoutSeconds()))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new AuthException("OIDC 授权码交换失败");
            return objectMapper.readTree(response.body());
        } catch (AuthException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new AuthException("OIDC 授权码交换失败");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AuthException("OIDC 授权码交换已中断");
        }
    }

    private void ensureEnabled() {
        if (!properties.isEnabled()) throw new AuthException("统一登录未启用");
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String withQuery(String endpoint, String query) {
        return endpoint + (endpoint.contains("?") ? "&" : "?") + query;
    }

    private record CachedJwks(Map<String, PublicKey> keys, Instant expiresAt) {}

    public record AuthorizationRequest(String url, String state) {}
    public record CodeExchange(Claims claims, String returnPath) {}
}
