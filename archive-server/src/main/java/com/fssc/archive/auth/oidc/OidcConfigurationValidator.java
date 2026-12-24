package com.fssc.archive.auth.oidc;

import java.net.URI;

import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

@Component
public class OidcConfigurationValidator {

    private final OidcProperties properties;

    public OidcConfigurationValidator(OidcProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void validate() {
        if (!properties.isEnabled()) return;
        requireUrl("issuer", properties.getIssuer());
        requireText("client-id", properties.getClientId());
        requireText("client-secret", properties.getClientSecret());
        requireText("username-claim", properties.getUsernameClaim());
        requireUrl("authorization-endpoint", properties.getAuthorizationEndpoint());
        requireUrl("token-endpoint", properties.getTokenEndpoint());
        requireUrl("jwks-uri", properties.getJwksUri());
        requireUrl("redirect-uri", properties.getRedirectUri());
        requireUrl("frontend-base-url", properties.getFrontendBaseUrl());
        boolean hasOpenIdScope = java.util.Arrays.stream(properties.getScopes().split("\\s+"))
                .anyMatch("openid"::equals);
        if (!hasOpenIdScope) {
            throw new IllegalStateException("archive.oidc.scopes 必须包含 openid");
        }
        if (properties.getLoginTtlSeconds() < 60 || properties.getLoginTtlSeconds() > 900) {
            throw new IllegalStateException("archive.oidc.login-ttl-seconds 必须在 60~900 之间");
        }
    }

    private void requireText(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("OIDC 已启用但 archive.oidc." + name + " 未配置");
        }
    }

    private void requireUrl(String name, String value) {
        requireText(name, value);
        try {
            URI uri = URI.create(value);
            boolean secure = "https".equalsIgnoreCase(uri.getScheme());
            boolean localHttp = properties.isAllowInsecureHttp() && "http".equalsIgnoreCase(uri.getScheme());
            if ((!secure && !localHttp) || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException ex) {
            throw new IllegalStateException("archive.oidc." + name + " 必须是合法的 HTTPS 地址", ex);
        }
    }
}
