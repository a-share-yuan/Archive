package com.fssc.archive.auth.oidc;

import java.util.Objects;

import org.springframework.stereotype.Service;

import com.fssc.archive.auth.ArchiveAuthService;
import com.fssc.archive.auth.dto.LoginResponse;
import com.fssc.archive.auth.entity.SysUser;
import com.fssc.archive.auth.mapper.SysUserMapper;
import com.fssc.archive.framework.security.ArchiveTokenService;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OidcAuthService {

    private final OidcProperties properties;
    private final SysUserMapper userMapper;
    private final ArchiveAuthService authService;
    private final ArchiveTokenService tokenService;

    public LoginResponse login(Claims claims, String clientIp) {
        String username = claimText(claims, properties.getUsernameClaim()).trim();
        if (username.isBlank()) throw new com.fssc.archive.auth.AuthException("OIDC 声明未映射到本地用户名");
        SysUser user = userMapper.selectByUsername(username);
        if (user == null) throw new com.fssc.archive.auth.AuthException("统一登录账号尚未在档案系统登记");
        if ("DISABLED".equalsIgnoreCase(user.getStatus())) {
            throw new com.fssc.archive.auth.AuthException("统一登录账号已被禁用");
        }
        if (authService.isLocked(user)) throw new com.fssc.archive.auth.AuthException("统一登录账号已被锁定");
        validateTenant(user, claims);
        authService.recordSuccess(user);
        String token = tokenService.createToken(authService.buildLoginUser(user));
        authService.recordLogin(user.getId());
        authService.log(user.getUsername(), clientIp, "SUCCESS", "OIDC 统一登录");
        return new LoginResponse(token, authService.buildUserInfo(user));
    }

    private void validateTenant(SysUser user, Claims claims) {
        String claim = properties.getTenantIdClaim();
        if (claim == null || claim.isBlank()) return;
        String value = claimText(claims, claim).trim();
        if (value.isBlank()) return;
        Long localTenant = user.getTenantId() == null ? 1L : user.getTenantId();
        try {
            if (!Objects.equals(localTenant, Long.valueOf(value))) {
                throw new com.fssc.archive.auth.AuthException("统一登录租户与本地账号不一致");
            }
        } catch (NumberFormatException ex) {
            throw new com.fssc.archive.auth.AuthException("统一登录租户声明格式错误");
        }
    }

    private String claimText(Claims claims, String name) {
        Object value = claims.get(name);
        return value == null ? "" : value.toString();
    }
}
