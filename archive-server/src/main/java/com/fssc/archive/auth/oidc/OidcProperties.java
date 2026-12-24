package com.fssc.archive.auth.oidc;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

@Component
@ConfigurationProperties(prefix = "archive.oidc")
@Getter
@Setter
public class OidcProperties {

    private boolean enabled;
    private String issuer = "";
    private String clientId = "";
    private String clientSecret = "";
    private String authorizationEndpoint = "";
    private String tokenEndpoint = "";
    private String jwksUri = "";
    private String redirectUri = "";
    private String frontendBaseUrl = "http://127.0.0.1:8097";
    private String scopes = "openid profile email";
    private String usernameClaim = "preferred_username";
    private String tenantIdClaim = "tenant_id";
    private boolean allowInsecureHttp;
    private boolean secureCookies = true;
    private int loginTtlSeconds = 300;
    private int connectTimeoutSeconds = 5;
    private int readTimeoutSeconds = 10;
}
