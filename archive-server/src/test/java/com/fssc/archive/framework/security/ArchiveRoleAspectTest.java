package com.fssc.archive.framework.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.auth.service.ArchivePermissionService;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.annotation.RequiresRole;

class ArchiveRoleAspectTest {
    private final ArchivePermissionService permissionService = mock(ArchivePermissionService.class);
    private final ArchiveRoleAspect aspect = new ArchiveRoleAspect(permissionService);

    @AfterEach
    void clearContext() {
        UserContext.clear();
    }

    @Test
    void wildcardAdminCannotImpersonateSecurityAuditor() throws Throwable {
        LoginUser admin = new LoginUser();
        admin.setUsername("admin");
        admin.setPerms(Set.of("*:*:*"));
        UserContext.set(admin);
        when(permissionService.rolesOf("admin")).thenReturn(Set.of("ADMIN"));
        ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
        RequiresRole annotation = mock(RequiresRole.class);
        when(annotation.value()).thenReturn("SECURITY_AUDITOR");

        assertThrows(BizException.class, () -> aspect.around(point, annotation));

        verify(point, never()).proceed();
    }

    @Test
    void dedicatedAuditorCanProceed() throws Throwable {
        LoginUser auditor = new LoginUser();
        auditor.setUsername("auditor");
        UserContext.set(auditor);
        when(permissionService.rolesOf("auditor")).thenReturn(Set.of("SECURITY_AUDITOR"));
        ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
        Object expected = new Object();
        when(point.proceed()).thenReturn(expected);
        RequiresRole annotation = mock(RequiresRole.class);
        when(annotation.value()).thenReturn("SECURITY_AUDITOR");

        assertEquals(expected, aspect.around(point, annotation));
    }
}
