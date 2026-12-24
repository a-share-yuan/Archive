package com.fssc.archive.auth.oidc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.auth.ArchiveAuthService;
import com.fssc.archive.auth.AuthException;
import com.fssc.archive.auth.dto.LoginResponse;
import com.fssc.archive.auth.entity.SysUser;
import com.fssc.archive.auth.mapper.SysUserMapper;
import com.fssc.archive.framework.security.ArchiveTokenService;
import com.fssc.archive.framework.security.LoginUser;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

class OidcAuthServiceTest {

    private final OidcProperties properties = new OidcProperties();
    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final ArchiveAuthService authService = mock(ArchiveAuthService.class);
    private final ArchiveTokenService tokenService = mock(ArchiveTokenService.class);
    private final OidcAuthService service = new OidcAuthService(
            properties, userMapper, authService, tokenService);

    @BeforeEach
    void setUp() {
        properties.setUsernameClaim("preferred_username");
        properties.setTenantIdClaim("tenant_id");
    }

    @Test
    void mappedActiveUserReceivesLocalRbacToken() {
        SysUser user = user("archive-user", "ENABLED", 2L);
        LoginUser loginUser = new LoginUser();
        LoginResponse.UserInfo info = new LoginResponse.UserInfo(
                7L, "archive-user", "档案用户", 2L, null, "INTERNAL",
                List.of("ARCHIVE_READER"), List.of(), List.of("archive:read"), null);
        when(userMapper.selectByUsername("archive-user")).thenReturn(user);
        when(authService.buildLoginUser(user)).thenReturn(loginUser);
        when(authService.buildUserInfo(user)).thenReturn(info);
        when(tokenService.createToken(loginUser)).thenReturn("local-token");

        LoginResponse response = service.login(claims("archive-user", "2"), "192.0.2.10");

        assertEquals("local-token", response.getToken());
        assertEquals(info, response.getUser());
        verify(authService).recordSuccess(user);
        verify(authService).recordLogin(7L);
        verify(authService).log("archive-user", "192.0.2.10", "SUCCESS", "OIDC 统一登录");
        verify(authService).buildLoginUser(user);
        verify(authService).buildUserInfo(user);
    }

    @Test
    void unmappedIdentityIsRejected() {
        when(userMapper.selectByUsername("unknown")).thenReturn(null);

        assertThrows(AuthException.class, () -> service.login(claims("unknown", "2"), "192.0.2.10"));
        verifyNoInteractions(authService, tokenService);
    }

    @Test
    void disabledIdentityIsRejected() {
        SysUser user = user("archive-user", "DISABLED", 2L);
        when(userMapper.selectByUsername("archive-user")).thenReturn(user);

        assertThrows(AuthException.class, () -> service.login(claims("archive-user", "2"), "192.0.2.10"));
        verify(authService, never()).recordSuccess(any());
        verifyNoInteractions(tokenService);
    }

    @Test
    void lockedIdentityIsRejected() {
        SysUser user = user("archive-user", "ENABLED", 2L);
        user.setLockedUntil(LocalDateTime.now().plusMinutes(10));
        when(userMapper.selectByUsername("archive-user")).thenReturn(user);
        when(authService.isLocked(user)).thenReturn(true);

        assertThrows(AuthException.class, () -> service.login(claims("archive-user", "2"), "192.0.2.10"));
        verify(authService, never()).recordSuccess(any());
        verifyNoInteractions(tokenService);
    }

    @Test
    void mismatchedTenantIsRejected() {
        SysUser user = user("archive-user", "ENABLED", 2L);
        when(userMapper.selectByUsername("archive-user")).thenReturn(user);

        assertThrows(AuthException.class, () -> service.login(claims("archive-user", "3"), "192.0.2.10"));
        verify(authService, never()).recordSuccess(any());
        verifyNoInteractions(tokenService);
    }

    @Test
    void malformedTenantIsRejected() {
        SysUser user = user("archive-user", "ENABLED", 2L);
        when(userMapper.selectByUsername("archive-user")).thenReturn(user);

        assertThrows(AuthException.class, () -> service.login(claims("archive-user", "not-a-number"), "192.0.2.10"));
        verifyNoInteractions(tokenService);
    }

    @Test
    void missingUsernameClaimIsRejected() {
        assertThrows(AuthException.class, () -> service.login(Jwts.claims().build(), "192.0.2.10"));
        verifyNoInteractions(userMapper, authService, tokenService);
    }

    private Claims claims(String username, String tenant) {
        return Jwts.claims()
                .add("preferred_username", username)
                .add("tenant_id", tenant)
                .build();
    }

    private SysUser user(String username, String status, Long tenantId) {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername(username);
        user.setRealName("档案用户");
        user.setStatus(status);
        user.setTenantId(tenantId);
        user.setDataScope(1);
        return user;
    }
}
