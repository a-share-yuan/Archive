package com.fssc.archive.framework.config;

import java.net.URI;
import java.util.Locale;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.fssc.archive.framework.security.ArchiveTokenService;
import com.fssc.archive.integration.ArchiveBridgeSigner;

import jakarta.annotation.PostConstruct;

@Component
public class ArchiveSecurityStartup {

    private final ArchiveTokenService tokenService;
    private final Environment environment;

    public ArchiveSecurityStartup(ArchiveTokenService tokenService, Environment environment) {
        this.tokenService = tokenService;
        this.environment = environment;
    }

    @PostConstruct
    public void validate() {
        boolean testProfile = environment.acceptsProfiles("test");
        if (!testProfile && !environment.getProperty("archive.jwt.verify-signature", Boolean.class, true)) {
            throw new IllegalStateException("生产环境禁止关闭 JWT 验签");
        }
        tokenService.checkSecret();
        if (!testProfile) {
            String auditSecret = environment.getProperty("archive.audit.hmac-secret", "");
            if (auditSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException("生产环境要求 ARCHIVE_AUDIT_HMAC_SECRET 至少 32 字节");
            }
        }

        String mode = environment.getProperty("archive.integration.mode", "http").trim().toLowerCase(Locale.ROOT);
        if (!"http".equals(mode) && !"stub".equals(mode)) {
            throw new IllegalStateException("archive.integration.mode 仅支持 http 或 stub");
        }
        if ("http".equals(mode)) {
            String secret = environment.getProperty("archive.integration.secret", "");
            if (!ArchiveBridgeSigner.hasSecret(secret)) {
                throw new IllegalStateException("HTTP 集成模式要求 ARCHIVE_BRIDGE_SECRET 至少 32 字节");
            }
            validateBaseUrl(environment.getProperty("archive.integration.base-url", ""));
        }
    }

    private static void validateBaseUrl(String value) {
        try {
            URI uri = URI.create(value);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException ex) {
            throw new IllegalStateException("archive.integration.base-url 必须是合法的 HTTP(S) 地址", ex);
        }
    }
}
