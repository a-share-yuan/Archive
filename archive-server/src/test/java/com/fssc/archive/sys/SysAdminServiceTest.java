package com.fssc.archive.sys;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fssc.archive.auth.ArchiveAuthService;
import com.fssc.archive.auth.ArchivePasswordService;
import com.fssc.archive.auth.SecurityConfigService;
import com.fssc.archive.auth.entity.SysRole;
import com.fssc.archive.auth.entity.SysUser;
import com.fssc.archive.auth.entity.SysUserRole;
import com.fssc.archive.auth.mapper.SysLoginLogMapper;
import com.fssc.archive.auth.mapper.SysMenuMapper;
import com.fssc.archive.auth.mapper.SysPermissionMapper;
import com.fssc.archive.auth.mapper.SysRoleMapper;
import com.fssc.archive.auth.mapper.SysRoleMenuMapper;
import com.fssc.archive.auth.mapper.SysRolePermissionMapper;
import com.fssc.archive.auth.mapper.SysUserMapper;
import com.fssc.archive.auth.mapper.SysUserRoleMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.tenant.TenantContext;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;

class SysAdminServiceTest {
    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final SysRoleMapper roleMapper = mock(SysRoleMapper.class);
    private final SysUserRoleMapper userRoleMapper = mock(SysUserRoleMapper.class);
    private final ArchiveAuthService authService = mock(ArchiveAuthService.class);
    private final SysAdminService service = new SysAdminService(
            userMapper,
            roleMapper,
            mock(SysMenuMapper.class),
            mock(SysPermissionMapper.class),
            userRoleMapper,
            mock(SysRoleMenuMapper.class),
            mock(SysRolePermissionMapper.class),
            mock(SysLoginLogMapper.class),
            authService,
            mock(ArchivePasswordService.class),
            mock(SecurityConfigService.class));

    @BeforeEach
    void setUp() {
        TenantContext.set(1L);
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new Configuration(), "");
        TableInfoHelper.initTableInfo(assistant, SysRole.class);
        TableInfoHelper.initTableInfo(assistant, SysUserRole.class);
        when(userMapper.selectByAdminGroup("SYS_ADMIN")).thenReturn(List.of());
    }

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    void deleteUserUsesLogicDeleteInsteadOfContradictoryEntityUpdate() {
        SysUser user = new SysUser();
        user.setId(6L);
        user.setUsername("dev06-ui-63971660");
        user.setTenantId(1L);
        when(userMapper.selectById(6L)).thenReturn(user);

        service.deleteUser(6L);

        verify(userMapper).deleteById(6L);
        verify(userMapper, never()).updateById(any(SysUser.class));
    }

    @Test
    void deleteUserRejectsBuiltInAdministrator() {
        SysUser admin = new SysUser();
        admin.setId(1L);
        admin.setUsername("admin");
        admin.setTenantId(1L);
        when(userMapper.selectById(1L)).thenReturn(admin);

        assertThrows(BizException.class, () -> service.deleteUser(1L));

        verify(userMapper, never()).deleteById(any());
    }

    @Test
    void rejectsMultipleSecurityRolesOnOneAccount() {
        user(9L, "security-user");
        when(roleMapper.selectList(any())).thenReturn(List.of(role("ADMIN"), role("SECURITY_OFFICER")));

        BizException error = assertThrows(BizException.class,
                () -> service.assignRoles(9L, List.of("ADMIN", "SECURITY_OFFICER")));

        assertTrue(error.getMessage().endsWith("系统管理员、安全保密员、安全审计员必须由不同账号担任"));
        verify(userRoleMapper, never()).delete(any());
        verify(userRoleMapper, never()).insert(any(SysUserRole.class));
    }

    @Test
    void rejectsSecurityRoleForSystemAdminGroupMember() {
        SysUser groupAdmin = user(10L, "group-admin");
        when(roleMapper.selectList(any())).thenReturn(List.of(role("SECURITY_AUDITOR")));
        when(userMapper.selectByAdminGroup("SYS_ADMIN")).thenReturn(List.of(groupAdmin));

        assertThrows(BizException.class, () -> service.assignRoles(10L, List.of("SECURITY_AUDITOR")));

        verify(userRoleMapper, never()).delete(any());
    }

    @Test
    void rejectsMissingOrDisabledRoleBeforeChangingAssignments() {
        user(11L, "clerk");
        when(roleMapper.selectList(any())).thenReturn(List.of(role("ARCHIVE_CLERK")));

        assertThrows(BizException.class, () -> service.assignRoles(11L, List.of("ARCHIVE_CLERK", "MISSING")));

        verify(userRoleMapper, never()).delete(any());
    }

    @Test
    void assignsValidRolesAfterValidation() {
        user(12L, "auditor");
        when(roleMapper.selectList(any())).thenReturn(List.of(role("SECURITY_AUDITOR")));

        service.assignRoles(12L, List.of(" SECURITY_AUDITOR ", "SECURITY_AUDITOR"));

        verify(userRoleMapper).delete(any());
        verify(userRoleMapper).insert(any(SysUserRole.class));
    }

    @Test
    void rejectsCaseVariantsOfMultipleSecurityRoles() {
        user(13L, "case-user");
        when(roleMapper.selectList(any())).thenReturn(List.of(role("ADMIN"), role("SECURITY_AUDITOR")));

        assertThrows(BizException.class,
                () -> service.assignRoles(13L, List.of("admin", "security_auditor")));

        verify(userRoleMapper, never()).delete(any());
    }

    @Test
    void securityOfficerCannotResetProtectedAccount() {
        user(14L, "protected-admin");
        SysUserRole adminRole = new SysUserRole();
        adminRole.setRoleCode("ADMIN");
        when(userRoleMapper.selectList(any())).thenReturn(List.of(adminRole));

        assertThrows(BizException.class, () -> service.resetPassword(14L, "Valid!Password-2026"));

        verify(authService, never()).resetPassword(any(), any());
    }

    @Test
    void securityOfficerCanResetBusinessAccount() {
        user(15L, "business-user");
        when(userRoleMapper.selectList(any())).thenReturn(List.of());

        service.resetPassword(15L, "Valid!Password-2026");

        verify(authService).resetPassword(15L, "Valid!Password-2026");
    }

    @Test
    void rejectsUserMutationAcrossTenants() {
        SysUser otherTenant = user(16L, "other-tenant-user");
        otherTenant.setTenantId(2L);

        assertThrows(BizException.class, () -> service.deleteUser(16L));

        verify(userMapper, never()).deleteById(any());
    }

    private SysUser user(Long id, String username) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setTenantId(1L);
        when(userMapper.selectById(id)).thenReturn(user);
        return user;
    }

    private SysRole role(String code) {
        SysRole role = new SysRole();
        role.setRoleCode(code);
        role.setStatus("ACTIVE");
        return role;
    }
}
