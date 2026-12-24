package com.fssc.archive.framework.security;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

import com.fssc.archive.auth.service.ArchivePermissionService;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.annotation.RequiresRole;

@Aspect
@Component
public class ArchiveRoleAspect {
    private final ArchivePermissionService permissionService;

    public ArchiveRoleAspect(ArchivePermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @Around("@annotation(requiresRole)")
    public Object around(ProceedingJoinPoint point, RequiresRole requiresRole) throws Throwable {
        LoginUser user = UserContext.get();
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        String required = requiresRole.value();
        boolean allowed = "ADMIN".equals(required)
                ? permissionService.isSystemAdmin(user.getUsername())
                : permissionService.rolesOf(user.getUsername()).contains(required);
        if (!allowed) {
            throw new BizException(ErrorCode.PERMISSION_DENIED, "仅" + required + "角色可执行此操作");
        }
        return point.proceed();
    }
}
