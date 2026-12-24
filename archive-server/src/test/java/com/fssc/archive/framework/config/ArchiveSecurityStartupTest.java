package com.fssc.archive.framework.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import com.fssc.archive.framework.security.ArchiveTokenService;

class ArchiveSecurityStartupTest {

    private final ArchiveTokenService tokenService = mock(ArchiveTokenService.class);

    @Test
    void httpModeRequiresStrongBridgeSecret() {
        MockEnvironment env = httpEnvironment();
        env.setProperty("archive.integration.secret", "short");
        assertThrows(IllegalStateException.class, () -> new ArchiveSecurityStartup(tokenService, env).validate());
        verify(tokenService).checkSecret();
    }

    @Test
    void httpModeAcceptsConfiguredSecretAndAbsoluteUrl() {
        MockEnvironment env = httpEnvironment();
        env.setProperty("archive.integration.secret", "0123456789abcdef0123456789abcdef");
        assertDoesNotThrow(() -> new ArchiveSecurityStartup(tokenService, env).validate());
    }

    @Test
    void httpModeRejectsInvalidBaseUrl() {
        MockEnvironment env = httpEnvironment();
        env.setProperty("archive.integration.secret", "0123456789abcdef0123456789abcdef");
        env.setProperty("archive.integration.base-url", "file:///tmp/bridge");
        assertThrows(IllegalStateException.class, () -> new ArchiveSecurityStartup(tokenService, env).validate());
    }

    @Test
    void unknownModeFailsClosed() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("archive.integration.mode", "disabled");
        env.setProperty("archive.audit.hmac-secret", "0123456789abcdef0123456789abcdef");
        assertThrows(IllegalStateException.class, () -> new ArchiveSecurityStartup(tokenService, env).validate());
    }

    @Test
    void explicitStubModeDoesNotRequireBridgeSecret() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("archive.integration.mode", "stub");
        env.setProperty("archive.audit.hmac-secret", "0123456789abcdef0123456789abcdef");
        assertDoesNotThrow(() -> new ArchiveSecurityStartup(tokenService, env).validate());
    }

    @Test
    void productionRequiresStrongAuditSecret() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("archive.integration.mode", "stub");
        assertThrows(IllegalStateException.class, () -> new ArchiveSecurityStartup(tokenService, env).validate());

        env.setProperty("archive.audit.hmac-secret", "short");
        assertThrows(IllegalStateException.class, () -> new ArchiveSecurityStartup(tokenService, env).validate());
    }

    @Test
    void productionRejectsDisabledJwtVerificationBeforeSecretCheck() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("archive.jwt.verify-signature", "false");
        assertThrows(IllegalStateException.class, () -> new ArchiveSecurityStartup(tokenService, env).validate());
        verify(tokenService, never()).checkSecret();
    }

    private static MockEnvironment httpEnvironment() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("archive.integration.mode", "http");
        env.setProperty("archive.integration.base-url", "http://127.0.0.1:8089");
        env.setProperty("archive.audit.hmac-secret", "0123456789abcdef0123456789abcdef");
        return env;
    }
}
