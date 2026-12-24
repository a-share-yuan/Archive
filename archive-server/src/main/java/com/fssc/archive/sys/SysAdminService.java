package com.fssc.archive.sys;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.auth.ArchiveAuthService;
import com.fssc.archive.auth.ArchivePasswordService;
import com.fssc.archive.auth.SecurityConfigService;
import com.fssc.archive.auth.entity.*;
import com.fssc.archive.auth.mapper.*;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;

import lombok.RequiredArgsConstructor;

/** 后台管理服务（照搬 BCP SysUserController / SysRoleController 语义）。 */
@Service
@RequiredArgsConstructor
public class SysAdminService {
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final SysPermissionMapper permMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysRolePermissionMapper rolePermMapper;
    private final SysLoginLogMapper loginLogMapper;
    private final ArchiveAuthService authService;
    private final ArchivePasswordService passwordService;
    private final SecurityConfigService config;

    // ---------- 用户 ----------
    public IPage<SysUser> userPage(int page, int size, String keyword) {
        Page<SysUser> p = new Page<>(page, size);
        return userMapper.selectPage(p, Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getTenantId, TenantContext.getTenantId())
                .like(keyword != null && !keyword.isBlank(), SysUser::getUsername, keyword)
                .eq(SysUser::getDelFlag, 0)
                .orderByDesc(SysUser::getId));
    }

    public PageResult<SysUserOption> userOptions(int page, int size, String keyword,
                                                   Long companyId, List<Long> ids) {
        LoginUser current = UserContext.getRequired();
        Long scopedCompanyId = currentCompany(current, companyId);
        long pageNum = Math.max(1L, page);
        long pageSize = Math.min(200L, Math.max(1L, size));
        String term = ids != null && !ids.isEmpty() ? "" : keyword == null ? "" : keyword.trim();
        Page<SysUser> result = new Page<>(pageNum, pageSize);
        userMapper.selectPage(result, Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getTenantId, current.getTenantId())
                .eq(scopedCompanyId != null, SysUser::getCompanyId, scopedCompanyId)
                .eq(SysUser::getStatus, "ACTIVE")
                .eq(SysUser::getDelFlag, 0)
                .ne(SysUser::getUsername, "admin")
                .in(ids != null && !ids.isEmpty(), SysUser::getId, ids)
                .and(!term.isEmpty(), query -> query
                        .like(SysUser::getUsername, term)
                        .or().like(SysUser::getRealName, term))
                .orderByAsc(SysUser::getRealName)
                .orderByAsc(SysUser::getId));
        return PageResult.of(result.getRecords().stream().map(SysUserOption::from).toList(),
                result.getTotal(), pageNum, pageSize);
    }

    public Map<Long, String> displayNames(Collection<Long> userIds) {
        Set<Long> ids = userIds == null ? Set.of() : userIds.stream()
                .filter(Objects::nonNull).filter(id -> id > 0).collect(java.util.stream.Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        LoginUser current = UserContext.getRequired();
        return userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                        .eq(SysUser::getTenantId, current.getTenantId())
                        .in(SysUser::getId, ids))
                .stream().collect(java.util.stream.Collectors.toMap(
                        SysUser::getId, SysAdminService::displayName, (left, right) -> left, LinkedHashMap::new));
    }

    public Map<Long, String> validateBusinessUsers(Collection<Long> userIds, String businessLabel) {
        Set<Long> ids = userIds == null ? Set.of() : userIds.stream()
                .filter(Objects::nonNull).filter(id -> id > 0).collect(java.util.stream.Collectors.toSet());
        if (ids.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择" + businessLabel);
        }
        LoginUser current = UserContext.getRequired();
        List<SysUser> users = userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getTenantId, current.getTenantId())
                .eq(current.getCompanyId() != null, SysUser::getCompanyId, current.getCompanyId())
                .eq(SysUser::getStatus, "ACTIVE")
                .eq(SysUser::getDelFlag, 0)
                .ne(SysUser::getUsername, "admin")
                .in(SysUser::getId, ids));
        if (users.size() != ids.size()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    businessLabel + "不存在、已停用或不属于当前单位");
        }
        return users.stream().collect(java.util.stream.Collectors.toMap(
                SysUser::getId, SysAdminService::displayName, (left, right) -> left, LinkedHashMap::new));
    }

    private Long currentCompany(LoginUser current, Long requestedCompanyId) {
        if (current.getCompanyId() != null && requestedCompanyId != null
                && !current.getCompanyId().equals(requestedCompanyId)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "不能查询其他单位的用户");
        }
        return current.getCompanyId() == null ? requestedCompanyId : current.getCompanyId();
    }

    private static String displayName(SysUser user) {
        String realName = user.getRealName() == null ? "" : user.getRealName().trim();
        return !realName.isEmpty() ? realName : user.getUsername();
    }

    public SysUser userDetail(Long id) { return ownedUser(id); }

    public Long createUser(SysUser u, String password) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new BizException(ErrorCode.TENANT_CONTEXT_MISSING, "新增用户缺少租户上下文");
        if (userMapper.selectByUsername(u.getUsername()) != null)
            throw new BizException(ErrorCode.PARAM_INVALID.getCode(), "用户名已存在");
        String raw = (password == null || password.isBlank())
                ? config.get(SecurityConfigService.KEY_PWD_MIN, "10") + "位默认口令请重置" : password;
        if (password != null && !password.isBlank()) authService.validateNewPassword(u.getUsername(), password);
        u.setPasswordHash(passwordService.encode(raw));
        u.setStatus("ACTIVE");
        u.setTenantId(tenantId);
        u.setDataScope(u.getDataScope() == null ? 1 : u.getDataScope());
        u.setFailCount(0);
        u.setPwdUpdatedTime(LocalDateTime.now());
        u.setCreateTime(LocalDateTime.now());
        u.setDelFlag(0);
        userMapper.insert(u);
        return u.getId();
    }

    public void updateUser(Long id, SysUser req) {
        SysUser u = ownedUser(id);
        u.setRealName(req.getRealName());
        u.setStatus(req.getStatus());
        u.setCompanyId(req.getCompanyId());
        u.setDeptId(req.getDeptId());
        if (req.getDataScope() != null) u.setDataScope(req.getDataScope());
        u.setUpdateTime(LocalDateTime.now());
        userMapper.updateById(u);
    }

    public void deleteUser(Long id) {
        SysUser u = ownedUser(id);
        if ("admin".equals(u.getUsername())) throw new BizException(ErrorCode.PARAM_INVALID.getCode(), "内置管理员不可删除");
        userMapper.deleteById(id);
    }

    public void resetPassword(Long id, String password) {
        SysUser u = ownedUser(id);
        boolean protectedAccount = userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                        .eq(SysUserRole::getUsername, u.getUsername())).stream()
                .map(SysUserRole::getRoleCode).anyMatch(SECURITY_ROLES::contains)
                || userMapper.selectByAdminGroup("SYS_ADMIN").stream()
                .anyMatch(admin -> u.getUsername().equals(admin.getUsername()));
        if (protectedAccount) {
            throw new BizException(ErrorCode.PARAM_INVALID, "安全保密员不得重置系统管理员或其他安全角色账号的口令");
        }
        authService.resetPassword(id, password);
    }

    private SysUser ownedUser(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) throw new BizException(ErrorCode.NOT_FOUND.getCode(), "用户不存在");
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null || !tenantId.equals(user.getTenantId())) {
            throw new BizException(ErrorCode.TENANT_CONTEXT_MISSING, "不能操作其他租户用户");
        }
        return user;
    }

    private static final Set<String> SECURITY_ROLES = Set.of("ADMIN", "SECURITY_OFFICER", "SECURITY_AUDITOR");

    @Transactional(rollbackFor = Exception.class)
    public void assignRoles(Long userId, List<String> roleCodes) {
        SysUser u = ownedUser(userId);
        Set<String> requested = new LinkedHashSet<>();
        if (roleCodes != null) {
            for (String code : roleCodes) {
                if (code != null && !code.isBlank()) requested.add(code.trim().toUpperCase(Locale.ROOT));
            }
        }
        Set<String> selected = new LinkedHashSet<>();
        if (!requested.isEmpty()) {
            List<SysRole> roles = roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                    .in(SysRole::getRoleCode, requested));
            if (roles.size() != requested.size() || roles.stream().anyMatch(r -> !"ACTIVE".equals(r.getStatus()))) {
                throw new BizException(ErrorCode.PARAM_INVALID, "角色不存在或已停用");
            }
            for (SysRole role : roles) selected.add(role.getRoleCode().toUpperCase(Locale.ROOT));
        }
        long securityRoleCount = selected.stream().filter(SECURITY_ROLES::contains).count();
        if (securityRoleCount > 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "系统管理员、安全保密员、安全审计员必须由不同账号担任");
        }
        boolean adminGroupMember = userMapper.selectByAdminGroup("SYS_ADMIN").stream()
                .anyMatch(admin -> u.getUsername().equals(admin.getUsername()));
        if (adminGroupMember && selected.stream().anyMatch(code -> !"ADMIN".equals(code))) {
            throw new BizException(ErrorCode.PARAM_INVALID, "系统管理员组成员不得兼任安全保密员、安全审计员或业务角色");
        }
        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUsername, u.getUsername()));
        for (String code : selected) {
            SysUserRole r = new SysUserRole();
            r.setUsername(u.getUsername());
            r.setRoleCode(code);
            r.setCreateTime(LocalDateTime.now());
            userRoleMapper.insert(r);
        }
    }

    public List<String> rolesOfUser(Long userId) {
        SysUser u = ownedUser(userId);
        return userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUsername, u.getUsername())).stream()
                .map(SysUserRole::getRoleCode).toList();
    }

    public Map<String, List<String>> rolesBatch(List<String> usernames) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (usernames == null || usernames.isEmpty()) return out;
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) return out;
        List<SysUser> users = userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getTenantId, tenantId)
                .in(SysUser::getUsername, usernames));
        for (SysUser user : users) {
            out.put(user.getUsername(), userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                    .eq(SysUserRole::getUsername, user.getUsername())).stream()
                    .map(SysUserRole::getRoleCode).toList());
        }
        return out;
    }

    // ---------- 角色 ----------
    public List<SysRole> roleList() {
        return roleMapper.selectList(Wrappers.<SysRole>lambdaQuery().orderByAsc(SysRole::getId));
    }

    public Long createRole(SysRole r) {
        if (roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery().eq(SysRole::getRoleCode, r.getRoleCode())) != null)
            throw new BizException(ErrorCode.PARAM_INVALID.getCode(), "角色编码已存在");
        r.setBuiltin(0);
        r.setStatus("ACTIVE");
        r.setRoleType(r.getRoleType() == null ? "BUSINESS" : r.getRoleType());
        r.setCreateTime(LocalDateTime.now());
        roleMapper.insert(r);
        return r.getId();
    }

    public void updateRole(Long id, SysRole req) {
        SysRole r = roleMapper.selectById(id);
        if (r == null) throw new BizException(ErrorCode.NOT_FOUND.getCode(), "角色不存在");
        r.setRoleName(req.getRoleName());
        r.setDescription(req.getDescription());
        r.setStatus(req.getStatus());
        r.setParentRoleCode(req.getParentRoleCode());
        r.setUpdateTime(LocalDateTime.now());
        roleMapper.updateById(r);
    }

    public void deleteRole(Long id) {
        SysRole r = roleMapper.selectById(id);
        if (r == null) return;
        if (r.getBuiltin() != null && r.getBuiltin() == 1)
            throw new BizException(ErrorCode.PARAM_INVALID.getCode(), "内置角色不可删除");
        roleMapper.deleteById(id);
        roleMenuMapper.delete(Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getRoleCode, r.getRoleCode()));
        rolePermMapper.delete(Wrappers.<SysRolePermission>lambdaQuery().eq(SysRolePermission::getRoleCode, r.getRoleCode()));
    }

    /** 角色授权菜单（先删后插）。 */
    public void assignMenus(String roleCode, List<String> menuCodes) {
        roleMenuMapper.delete(Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getRoleCode, roleCode));
        if (menuCodes != null) for (String code : menuCodes) {
            SysRoleMenu m = new SysRoleMenu(); m.setRoleCode(roleCode); m.setMenuCode(code);
            roleMenuMapper.insert(m);
        }
    }

    public List<String> menusOfRole(String roleCode) {
        return roleMenuMapper.selectList(Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getRoleCode, roleCode))
                .stream().map(SysRoleMenu::getMenuCode).toList();
    }

    /** 角色授权权限点。 */
    public void assignPermissions(String roleCode, List<String> permCodes) {
        rolePermMapper.delete(Wrappers.<SysRolePermission>lambdaQuery().eq(SysRolePermission::getRoleCode, roleCode));
        if (permCodes != null) for (String code : permCodes) {
            SysRolePermission p = new SysRolePermission(); p.setRoleCode(roleCode); p.setPermCode(code);
            rolePermMapper.insert(p);
        }
    }

    public List<String> permsOfRole(String roleCode) {
        return rolePermMapper.selectList(Wrappers.<SysRolePermission>lambdaQuery().eq(SysRolePermission::getRoleCode, roleCode))
                .stream().map(SysRolePermission::getPermCode).toList();
    }

    // ---------- 菜单 / 权限 / 日志 ----------
    public List<SysMenu> menuList() {
        return menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery().orderByAsc(SysMenu::getSortNo));
    }

    public void saveMenu(SysMenu m) {
        if (m.getId() == null) { m.setCreateTime(LocalDateTime.now()); menuMapper.insert(m); }
        else menuMapper.updateById(m);
    }

    public void deleteMenu(Long id) { menuMapper.deleteById(id); }

    public List<SysPermission> permList() {
        return permMapper.selectList(Wrappers.<SysPermission>lambdaQuery().orderByAsc(SysPermission::getSortNo));
    }

    public void savePerm(SysPermission p) {
        if (p.getId() == null) { p.setCreateTime(LocalDateTime.now()); permMapper.insert(p); }
        else permMapper.updateById(p);
    }

    public void deletePerm(Long id) { permMapper.deleteById(id); }

    public IPage<SysLoginLog> loginLogPage(int page, int size, String username, String result) {
        Page<SysLoginLog> p = new Page<>(page, size);
        return loginLogMapper.selectPage(p, Wrappers.<SysLoginLog>lambdaQuery()
                .like(username != null && !username.isBlank(), SysLoginLog::getUsername, username)
                .eq(result != null && !result.isBlank(), SysLoginLog::getResult, result)
                .orderByDesc(SysLoginLog::getId));
    }
}
