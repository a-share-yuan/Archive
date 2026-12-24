package com.fssc.archive.auth.oidc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class OidcConfigurationValidatorTest {

    @Test
    void disabledOidcDoesNotRequireExternalSettings() {
        OidcProperties properties = new OidcProperties();

        assertDoesNotThrow(new OidcConfigurationValidator(properties)::validate);
    }

    @Test
    void validConfigurationPasses() {
        assertDoesNotThrow(new OidcConfigurationValidator(validProperties())::validate);
    }

    @Test
    void missingClientIdFailsStartup() {
        OidcProperties properties = validProperties();
        properties.setClientId("");

        assertThrows(IllegalStateException.class, new OidcConfigurationValidator(properties)::validate);
    }

    @Test
    void insecureHttpRequiresExplicitOptIn() {
        OidcProperties properties = validProperties();
        properties.setIssuer("http://idp.example");

        assertThrows(IllegalStateException.class, new OidcConfigurationValidator(properties)::validate);

        properties.setAllowInsecureHttp(true);
        assertDoesNotThrow(new OidcConfigurationValidator(properties)::validate);
    }

    @Test
    void openidMustBeACompleteScope() {
        OidcProperties properties = validProperties();
        properties.setScopes("profile notopenid");

        assertThrows(IllegalStateException.class, new OidcConfigurationValidator(properties)::validate);
    }

    @Test
    void loginTtlMustStayWithinSupportedRange() {
        OidcProperties properties = validProperties();
        properties.setLoginTtlSeconds(30);

        assertThrows(IllegalStateException.class, new OidcConfigurationValidator(properties)::validate);
    }

    private OidcProperties validProperties() {
        OidcProperties properties = new OidcProperties();
        properties.setEnabled(true);
        properties.setIssuer("https://idp.example");
        properties.setClientId("archive-client");
        properties.setClientSecret("external-test-secret");
        properties.setAuthorizationEndpoint("https://idp.example/authorize");
        properties.setTokenEndpoint("https://idp.example/token");
        properties.setJwksUri("https://idp.example/jwks");
        properties.setRedirectUri("https://archive.example/api/auth/oidc/callback");
        properties.setFrontendBaseUrl("https://archive.example");
        return properties;
    }
}
