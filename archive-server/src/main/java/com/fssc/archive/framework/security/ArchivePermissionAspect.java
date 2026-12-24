package com.fssc.archive.framework.security;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;

import lombok.extern.slf4j.Slf4j;

/**
 * 权限切面 —— 档案系统的权限执行点。
 *
 * <p>本系统只有租户端（{@code /api/tenant/**}），无平台端；
 * 数据范围由 {@code OrgGuard}（公司级）与档案域自身的公司过滤承担。
 *
 * <p><b>两道校验</b>：
 * <ol>
 *   <li>{@code @RequiresPerm} —— 权限码判定（多码 OR，通配 {@code *:*:*} 放行）；</li>
 *   <li>{@code @RequiresFeature} —— 功能开关判定（{@code FSSC_ARCHIVE}）。</li>
 * </ol>
 *
 * <p><b>依赖闭包兜底</b>：沿用 {@link PermDependency#assertHolds}，
 * 持有 {@code compliance:archiveaccess:approve} 必须同时持有
 * {@code compliance:archiveaccess:list}——否则会出现"能批准却列不出申请"的错配。
 */
@Slf4j
@Aspect
@Component
public class ArchivePermissionAspect {

    @Around("@annotation(requiresPerm)")
    public Object aroundPerm(ProceedingJoinPoint pjp, RequiresPerm requiresPerm) throws Throwable {
        LoginUser user = UserContext.get();
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        if (!user.isAdmin()) {
            boolean pass = false;
            for (String code : requiresPerm.value()) {
                if (user.hasPerm(code)) {
                    // 依赖闭包：持有本码还须持有其前置码
                    PermDependency.assertHolds(user, code);
                    pass = true;
                    break;
                }
            }
            if (!pass) {
                throw new BizException(ErrorCode.PERMISSION_DENIED,
                        "缺少权限：" + String.join(" 或 ", requiresPerm.value()));
            }
        }
        return pjp.proceed();
    }

    @Around("@annotation(requiresFeature)")
    public Object aroundFeature(ProceedingJoinPoint pjp, RequiresFeature requiresFeature) throws Throwable {
        LoginUser user = UserContext.get();
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        if (!user.isAdmin()) {
            java.util.Set<String> features = user.getFeatures();
            if (features == null || !features.contains(requiresFeature.value())) {
                throw new BizException(ErrorCode.PERMISSION_DENIED,
                        "当前套餐未开通功能：" + requiresFeature.value());
            }
        }
        return pjp.proceed();
    }
}
