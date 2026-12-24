package com.fssc.archive.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;

import com.fssc.archive.auth.dto.LoginRequest;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.ArchiveTokenService;

class AuthControllerLocalLoginTest {

    @Test
    void disabledEmergencyLoginRejectsBeforeCredentialProcessing() {
        ArchiveAuthService authService = mock(ArchiveAuthService.class);
        ArchiveCaptchaService captchaService = mock(ArchiveCaptchaService.class);
        ArchiveTokenService tokenService = mock(ArchiveTokenService.class);
        SecurityConfigService config = mock(SecurityConfigService.class);
        ArchiveAuthProperties properties = new ArchiveAuthProperties();
        properties.setLocalLoginEnabled(false);
        AuthController controller = new AuthController(
                authService, captchaService, tokenService, config, properties);
        LoginRequest request = new LoginRequest();
        request.setUsername("archive-user");
        request.setPassword("not-used");

        BizException error = assertThrows(BizException.class, () -> controller.login(request, null));

        assertEquals(403, error.getCode());
        verifyNoInteractions(authService, captchaService, tokenService, config);
    }
}
