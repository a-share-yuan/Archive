package com.fssc.archive.auth.service;

import java.util.*;
import org.springframework.stereotype.Service;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fssc.archive.auth.entity.*;
import com.fssc.archive.auth.mapper.*;
import lombok.RequiredArgsConstructor;

/**
 * 权限引擎（照搬 BCP PermissionService + AdminGuard 的核心语义）。
 *
 * <p>有效权限 = 系统管理员通配 {@code *:*:*} ｜（角色权限（含通用角色继承）∪ 用户直授 ALLOW − 用户 DENY）。
 * 可见菜单 = 角色的 sys_role_menu（管理员全量）。</p>
 */
@Service
@RequiredArgsConstructor
public class ArchivePermissionService {
    /** 系统管理员全量权限码（与 archive 现有 LoginUser.isAdmin() 对齐）。 */
    public static final String ALL_PERMS = "*:*:*";
    public static final String ADMIN_ROLE = "ADMIN";

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRolePermissionMapper rolePermMapper;
    private final SysUserPermissionMapper userPermMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysMenuMapper menuMapper;

    /** 是否系统管理员（ADMIN 角色 或 SYS_ADMIN 管理员组成员）。 */
    public boolean isSystemAdmin(String username) {
        if (username == null || username.isBlank()) return false;
        long n = userRoleMapper.selectCount(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUsername, username).eq(SysUserRole::getRoleCode, ADMIN_ROLE));
        if (n > 0) return true;
        return userMapper.selectByAdminGroup("SYS_ADMIN").stream()
                .anyMatch(u -> username.equals(u.getUsername()));
    }

    /** 用户直接角色编码集合。 */
    public Set<String> rolesOf(String username) {
        Set<String> out = new LinkedHashSet<>();
        for (SysUserRole r : userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUsername, username))) out.add(r.getRoleCode());
        return out;
    }

    /** 展开角色：直接角色 + 沿 parent_role_code 上溯通用角色（最多 5 层防环）。 */
    public Set<String> expandRoles(String username) {
        Set<String> direct = rolesOf(username);
        if (direct.isEmpty()) return Set.of();
        Set<String> all = new LinkedHashSet<>(direct);
        Set<String> frontier = new HashSet<>(direct);
        for (int depth = 0; depth < 5 && !frontier.isEmpty(); depth++) {
            List<SysRole> parents = roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                    .in(SysRole::getRoleCode, frontier)
                    .eq(SysRole::getRoleType, "BUSINESS")
                    .isNotNull(SysRole::getParentRoleCode));
            Set<String> next = new HashSet<>();
            for (SysRole r : parents) {
                if (r.getParentRoleCode() != null && all.add(r.getParentRoleCode())) next.add(r.getParentRoleCode());
            }
            frontier = next;
        }
        return all;
    }

    /** 有效权限点（DENY 恒优先）。 */
    public Set<String> effectivePerms(String username) {
        if (username == null || username.isBlank()) return Set.of();
        if (isSystemAdmin(username)) return Set.of(ALL_PERMS);
        Set<String> roles = expandRoles(username);
        Set<String> perms = new LinkedHashSet<>();
        if (!roles.isEmpty()) {
            for (SysRolePermission rp : rolePermMapper.selectList(Wrappers.<SysRolePermission>lambdaQuery()
                    .in(SysRolePermission::getRoleCode, roles))) perms.add(rp.getPermCode());
        }
        List<SysUserPermission> direct = userPermMapper.selectList(Wrappers.<SysUserPermission>lambdaQuery()
                .eq(SysUserPermission::getUsername, username));
        for (SysUserPermission up : direct) {
            if ("ALLOW".equalsIgnoreCase(up.getGrantType())) perms.add(up.getPermCode());
        }
        for (SysUserPermission up : direct) {
            if ("DENY".equalsIgnoreCase(up.getGrantType())) perms.remove(up.getPermCode());
        }
        return Set.copyOf(perms);
    }

    /** 可见菜单编码（管理员全量；含父子补全）。 */
    public Set<String> visibleMenus(String username) {
        Set<String> codes = new LinkedHashSet<>();
        if (isSystemAdmin(username)) {
            for (SysMenu m : menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery())) codes.add(m.getMenuCode());
            return codes;
        }
        Set<String> roles = expandRoles(username);
        if (!roles.isEmpty()) {
            for (SysRoleMenu rm : roleMenuMapper.selectList(Wrappers.<SysRoleMenu>lambdaQuery()
                    .in(SysRoleMenu::getRoleCode, roles))) codes.add(rm.getMenuCode());
        }
        // 父子补全：子菜单可见时其分组目录也要可见
        if (!codes.isEmpty()) {
            for (SysMenu m : menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery())) {
                if (codes.contains(m.getMenuCode()) && m.getParentCode() != null
                        && !"ROOT".equals(m.getParentCode())) codes.add(m.getParentCode());
            }
        }
        return codes;
    }

    /** 功能开关（本系统固定开通 FSSC_ARCHIVE；预留按角色扩展）。 */
    public Set<String> featuresOf(String username) {
        return Set.of("FSSC_ARCHIVE");
    }
}
