package com.fssc.archive.framework.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fssc.archive.common.enums.SubjectType;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.crypto.Sm2JwtCodec;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;

/**
 * JWT 服务。legacy 模式使用共享 HMAC 密钥，dual/sm 模式签发 SM2 Token；
 * dual 模式同时接受历史 HS256/HS384/HS512 Token。
 */
@Service
@RequiredArgsConstructor
public class ArchiveTokenService {

    private static final String DEFAULT_SECRET = "fssc-default-secret-please-change-32bytes!!";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final ArchiveCryptoService crypto;
    private final Sm2JwtCodec sm2Jwt;

    @Value("${archive.jwt.secret:${FSSC_JWT_SECRET:}}")
    private String secret;

    @Value("${archive.jwt.expire-seconds:7200}")
    private long expireSeconds;

    @Value("${archive.jwt.allow-default-secret:false}")
    private boolean allowDefaultSecret;

    @Value("${archive.jwt.verify-signature:true}")
    private boolean verifySignature;

    public void checkSecret() {
        if (!verifySignature) {
            return;
        }
        if (crypto.acceptsLegacy()) {
            validateHmacSecret();
        }
        if (crypto.acceptsSm3()) {
            sm2Jwt.validate();
        }
    }

    private void validateHmacSecret() {
        if (secret == null || secret.trim().isEmpty()) {
            throw new IllegalStateException(
                    "archive.jwt.secret 未注入：请设置环境变量 ARCHIVE_JWT_SECRET（须与会计系统一致，>= 32 字节）");
        }
        if (DEFAULT_SECRET.equals(secret.trim())) {
            if (!allowDefaultSecret) {
                throw new IllegalStateException(
                        "archive.jwt.secret 仍是内置默认值：生产环境必须注入真实密钥");
            }
            logWarn();
        }
        if (secret.trim().getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("archive.jwt.secret 长度必须 >= 32 字节");
        }
    }

    private void logWarn() {
        org.slf4j.LoggerFactory.getLogger(ArchiveTokenService.class)
                .warn("[档案系统] 正在使用内置默认 JWT 密钥，仅允许本地开发使用");
    }

    public String createToken(LoginUser user) {
        if (crypto.writesSm3()) {
            return createSm2Token(user);
        }
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(String.valueOf(user.getUserId()))
                .claim("tenantId", user.getTenantId())
                .claim("username", user.getUsername())
                .claim("realName", user.getRealName())
                .claim("roles", user.getRoles() == null ? Set.of() : user.getRoles())
                .claim("perms", user.getPerms() == null ? Set.of() : user.getPerms())
                .claim("features", user.getFeatures() == null ? Set.of() : user.getFeatures())
                .claim("subjectType", user.getSubjectType() == null
                        ? SubjectType.TENANT.name() : user.getSubjectType().name())
                .claim("dataScope", user.getDataScope())
                .claim("companyId", user.getCompanyId())
                .issuedAt(new Date(now))
                .expiration(new Date(now + expireSeconds * 1000))
                .signWith(key())
                .compact();
    }

    private String createSm2Token(LoginUser user) {
        long now = System.currentTimeMillis() / 1000;
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", String.valueOf(user.getUserId()));
        claims.put("tenantId", user.getTenantId());
        claims.put("username", user.getUsername());
        claims.put("realName", user.getRealName());
        claims.put("roles", user.getRoles() == null ? Set.of() : user.getRoles());
        claims.put("perms", user.getPerms() == null ? Set.of() : user.getPerms());
        claims.put("features", user.getFeatures() == null ? Set.of() : user.getFeatures());
        claims.put("subjectType", user.getSubjectType() == null
                ? SubjectType.TENANT.name() : user.getSubjectType().name());
        claims.put("dataScope", user.getDataScope());
        claims.put("companyId", user.getCompanyId());
        claims.put("iat", now);
        claims.put("exp", now + expireSeconds);
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "SM2");
        header.put("typ", "JWT");
        String input = Sm2JwtCodec.encodeJson(header, objectMapper) + "."
                + Sm2JwtCodec.encodeJson(claims, objectMapper);
        return input + "." + sm2Jwt.sign(input);
    }

    public LoginUser parseToken(String token) {
        Map<String, Object> claims;
        if (verifySignature) {
            claims = parseSignedClaims(token);
        } else {
            try {
                String[] parts = token.split("\\.", -1);
                if (parts.length < 2) {
                    throw new IllegalArgumentException("Token 格式不正确");
                }
                claims = readMap(parts[1]);
            } catch (IOException | IllegalArgumentException error) {
                throw new IllegalArgumentException("Token claims 解析失败", error);
            }
        }
        return toLoginUser(claims);
    }

    private Map<String, Object> parseSignedClaims(String token) {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
                throw new JwtException("Token 格式不正确");
            }
            Map<String, Object> header = readMap(parts[0]);
            Object algorithm = header.get("alg");
            if ("SM2".equals(algorithm)) {
                if (!crypto.acceptsSm3()) {
                    throw new JwtException("当前模式不接受 SM2 Token");
                }
                String input = parts[0] + "." + parts[1];
                if (!sm2Jwt.verify(input, parts[2])) {
                    throw new JwtException("SM2 签名验证失败");
                }
                Map<String, Object> claims = readMap(parts[1]);
                validateSm2Time(claims);
                return claims;
            }
            if (!"HS256".equals(algorithm) && !"HS384".equals(algorithm) && !"HS512".equals(algorithm)) {
                throw new JwtException("不支持的 JWT 算法: " + algorithm);
            }
            if (!crypto.acceptsLegacy()) {
                throw new JwtException("当前模式不接受历史 HMAC Token");
            }
            return Jwts.parser()
                    .verifyWith(key())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException ex) {
            throw ex;
        } catch (IOException | IllegalArgumentException ex) {
            throw new JwtException("Token 解析失败", ex);
        }
    }

    private static void validateSm2Time(Map<String, Object> claims) {
        long now = System.currentTimeMillis();
        Object expiration = claims.get("exp");
        if (!(expiration instanceof Number)) {
            throw new JwtException("SM2 Token 缺少 exp");
        }
        if (((Number) expiration).doubleValue() * 1000 <= now) {
            throw new JwtException("SM2 Token 已过期");
        }
        Object notBefore = claims.get("nbf");
        if (notBefore instanceof Number number && number.doubleValue() * 1000 > now) {
            throw new JwtException("SM2 Token 尚未生效");
        }
    }

    private Map<String, Object> readMap(String encoded) throws IOException {
        return objectMapper.readValue(URL_DECODER.decode(encoded), new TypeReference<Map<String, Object>>() { });
    }

    private LoginUser toLoginUser(Map<String, Object> claims) {
        LoginUser user = new LoginUser();
        user.setUserId(Long.valueOf(String.valueOf(claims.get("sub"))));
        Object tenantId = claims.get("tenantId");
        if (tenantId != null) {
            user.setTenantId(Long.valueOf(tenantId.toString()));
        }
        user.setUsername(asString(claims.get("username")));
        user.setRealName(asString(claims.get("realName")));
        user.setRoles(asStringSet(claims.get("roles")));
        user.setPerms(asStringSet(claims.get("perms")));
        user.setFeatures(asStringSet(claims.get("features")));
        Object subjectType = claims.get("subjectType");
        if (subjectType != null) {
            user.setSubjectType(SubjectType.valueOf(subjectType.toString()));
        } else {
            user.setSubjectType(SubjectType.TENANT);
        }
        Object dataScope = claims.get("dataScope");
        if (dataScope != null) {
            user.setDataScope(Integer.valueOf(dataScope.toString()));
        }
        Object companyId = claims.get("companyId");
        if (companyId != null) {
            user.setCompanyId(Long.valueOf(companyId.toString()));
        }
        Object loginAt = claims.get("iat");
        if (loginAt != null) {
            if (loginAt instanceof Date d) {
                user.setLoginAt(d.getTime());
            } else if (loginAt instanceof Number n) {
                long seconds = n.longValue();
                user.setLoginAt(seconds < 1_000_000_000_000L ? seconds * 1000 : seconds);
            }
        }
        return user;
    }

    private SecretKey key() {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(bytes);
    }

    private static String asString(Object o) {
        return o == null ? null : o.toString();
    }

    @SuppressWarnings("unchecked")
    private static Set<String> asStringSet(Object o) {
        if (o == null) {
            return new HashSet<>();
        }
        if (o instanceof Iterable<?> items) {
            Set<String> out = new HashSet<>();
            for (Object item : items) {
                if (item != null) {
                    out.add(item.toString());
                }
            }
            return out;
        }
        return new HashSet<>();
    }
}
