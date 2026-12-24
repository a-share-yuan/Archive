package com.fssc.archive.framework.security;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限项依赖元数据。
 *
 * <p>规则：查看是执行、审批等操作的前置权限。权限表没有依赖列，因此依赖关系声明在代码中，
 * 供角色授权保存校验与端点运行时校验共同使用。</p>
 *
 * <p>依赖逐条显式声明，不按权限码前缀推断，避免误拦无关权限。</p>
 */
public final class PermDependency {

    /** 权限码 → 授予它之前必须同时持有的前置权限码 */
    private static final Map<String, List<String>> DEPENDS = Map.of(
            // 审批权限需配套申请查看权限，避免审批人无法核对申请内容。
            "compliance:archiveaccess:approve", List.of("compliance:archiveaccess:list"),
            // 归档审批要先能打开案卷核对卷内件与编页结果（「归档整理」页走档案查看权限）。
            "compliance:archive:approve", List.of("compliance:archive:list"),
            // 银行流水导入权限需配套查看权限，便于导入后核对结果。
            "op:bank:import", List.of("op:bank:list"),
            // 银企对账读写分离——写端点（自动对账/手工匹配/收款认领/回单归档/余额调整）
            // 用执行码 bank:reconcile:execute，查询仍用 bank:reconcile:list。
            // 执行是查看的后置：能执行对账的人必然要先能查对账结果（同向规则）。
            "bank:reconcile:execute", List.of("bank:reconcile:list"));

    private PermDependency() {
    }

    public static List<String> requiredOf(String perm) {
        List<String> dep = DEPENDS.get(perm);
        return dep == null ? List.of() : dep;
    }

    /**
     * 配置期校验：给定"角色授权保存后的权限码全集"，逐条核对依赖是否同批授予。
     * 违反则整单拒绝并列出全部违规项（避免改一次报一次），与 {@code assertReportDomainProjection} 同一风格。
     */
    public static void assertGrantClosure(Set<String> futurePerms) {
        if (futurePerms == null || futurePerms.isEmpty()) {
            return;
        }
        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : DEPENDS.entrySet()) {
            if (!futurePerms.contains(e.getKey())) {
                continue;
            }
            for (String need : e.getValue()) {
                if (!futurePerms.contains(need)) {
                    violations.add(e.getKey() + " 需同时授予前置权限 " + need);
                }
            }
        }
        if (!violations.isEmpty()) {
            throw new BizException(ErrorCode.PERMISSION_DENIED,
                    "权限项依赖不闭合（查看是其余权限的前置）：" + String.join("；", violations));
        }
    }

    /** 运行时兜底：登录人持有 perm，就必须持有其全部前置权限（通配码按 LoginUser.hasPerm 放行） */
    public static void assertHolds(LoginUser user, String perm) {
        List<String> need = requiredOf(perm);
        if (user == null || need.isEmpty()) {
            return;
        }
        Set<String> missing = new LinkedHashSet<>();
        for (String dep : need) {
            if (!user.hasPerm(dep)) {
                missing.add(dep);
            }
        }
        if (!missing.isEmpty()) {
            throw new BizException(ErrorCode.PERMISSION_DENIED,
                    "执行 " + perm + " 需同时具备前置权限：" + String.join("、", missing));
        }
    }
}
