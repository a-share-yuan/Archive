package com.fssc.archive.sys;

import java.util.*;

import org.springframework.web.bind.annotation.*;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fssc.archive.auth.entity.*;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.security.annotation.RequiresRole;

import lombok.RequiredArgsConstructor;

/**
 * 后台管理控制器（照搬 BCP SysUserController / SysRoleController / SysMenuController / SysPermissionController）。
 *
 * <p>权限码 {@code sys:user:list} / {@code sys:role:list} / {@code sys:menu:list} /
 * {@code sys:permission:list} / {@code sys:loginlog:list}；系统管理员通配放行。</p>
 */
@RestController
@RequestMapping("/api/tenant/sys")
@RequiredArgsConstructor
public class SysAdminController {
    private final SysAdminService service;

    public record CreateUserRequest(SysUser user, String password) {}
    public record ResetPasswordRequest(String password) {}

    // ---------- 用户管理 ----------
    @GetMapping("/user/options")
    public Result<PageResult<SysUserOption>> userOptions(@RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "20") int size,
                                                         @RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) Long companyId,
                                                         @RequestParam(required = false) List<Long> ids) {
        return Result.success(service.userOptions(page, size, keyword, companyId, ids));
    }

    @GetMapping("/user/page")
    @RequiresPerm("sys:user:list")
    public Result<IPage<SysUser>> userPage(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "20") int size,
                                           @RequestParam(required = false) String keyword) {
        return Result.success(service.userPage(page, size, keyword));
    }

    @GetMapping("/user/{id}")
    @RequiresPerm("sys:user:list")
    public Result<SysUser> userDetail(@PathVariable Long id) {
        return Result.success(service.userDetail(id));
    }

    @PostMapping("/user")
    @RequiresPerm("sys:user:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "CREATE", desc = "新增用户")
    public Result<Long> createUser(@RequestBody CreateUserRequest request) {
        return Result.success(service.createUser(request.user(), request.password()));
    }

    @PutMapping("/user/{id}")
    @RequiresPerm("sys:user:update")
    @OperLog(module = "SYS", operType = "UPDATE", desc = "编辑用户")
    public Result<Void> updateUser(@PathVariable Long id, @RequestBody SysUser u) {
        service.updateUser(id, u);
        return Result.success();
    }

    @DeleteMapping("/user/{id}")
    @RequiresPerm("sys:user:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "DELETE", desc = "删除用户")
    public Result<Void> deleteUser(@PathVariable Long id) {
        service.deleteUser(id);
        return Result.success();
    }

    @PostMapping("/user/{id}/reset-password")
    @RequiresPerm("sys:user:list")
    @RequiresRole("SECURITY_OFFICER")
    @OperLog(module = "SYS", operType = "UPDATE", desc = "重置口令")
    public Result<Void> resetPassword(@PathVariable Long id, @RequestBody ResetPasswordRequest request) {
        service.resetPassword(id, request.password());
        return Result.success();
    }

    @GetMapping("/user/{id}/roles")
    @RequiresPerm("sys:user:list")
    public Result<List<String>> rolesOfUser(@PathVariable Long id) {
        return Result.success(service.rolesOfUser(id));
    }

    @PutMapping("/user/{id}/roles")
    @RequiresPerm("sys:user:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "UPDATE", desc = "分配角色")
    public Result<Void> assignRoles(@PathVariable Long id, @RequestBody List<String> roleCodes) {
        service.assignRoles(id, roleCodes);
        return Result.success();
    }

    @GetMapping("/user-roles/batch")
    @RequiresPerm("sys:user:list")
    public Result<Map<String, List<String>>> rolesBatch(@RequestParam String usernames) {
        return Result.success(service.rolesBatch(Arrays.asList(usernames.split(","))));
    }

    // ---------- 角色管理 ----------
    @GetMapping("/role/list")
    @RequiresPerm("sys:role:list")
    public Result<List<SysRole>> roleList() { return Result.success(service.roleList()); }

    @PostMapping("/role")
    @RequiresPerm("sys:role:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "CREATE", desc = "新增角色")
    public Result<Long> createRole(@RequestBody SysRole r) { return Result.success(service.createRole(r)); }

    @PutMapping("/role/{id}")
    @RequiresPerm("sys:role:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "UPDATE", desc = "编辑角色")
    public Result<Void> updateRole(@PathVariable Long id, @RequestBody SysRole r) {
        service.updateRole(id, r); return Result.success();
    }

    @DeleteMapping("/role/{id}")
    @RequiresPerm("sys:role:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "DELETE", desc = "删除角色")
    public Result<Void> deleteRole(@PathVariable Long id) { service.deleteRole(id); return Result.success(); }

    @GetMapping("/role/{code}/menus")
    @RequiresPerm("sys:role:list")
    public Result<List<String>> menusOfRole(@PathVariable String code) { return Result.success(service.menusOfRole(code)); }

    @PutMapping("/role/{code}/menus")
    @RequiresPerm("sys:role:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "UPDATE", desc = "角色菜单授权")
    public Result<Void> assignMenus(@PathVariable String code, @RequestBody List<String> menuCodes) {
        service.assignMenus(code, menuCodes); return Result.success();
    }

    @GetMapping("/role/{code}/perms")
    @RequiresPerm("sys:role:list")
    public Result<List<String>> permsOfRole(@PathVariable String code) { return Result.success(service.permsOfRole(code)); }

    @PutMapping("/role/{code}/perms")
    @RequiresPerm("sys:role:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "UPDATE", desc = "角色权限授权")
    public Result<Void> assignPermissions(@PathVariable String code, @RequestBody List<String> permCodes) {
        service.assignPermissions(code, permCodes); return Result.success();
    }

    // ---------- 菜单管理 ----------
    @GetMapping("/menu/list")
    @RequiresPerm("sys:menu:list")
    public Result<List<SysMenu>> menuList() { return Result.success(service.menuList()); }

    @PostMapping("/menu")
    @RequiresPerm("sys:menu:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "CREATE", desc = "新增菜单")
    public Result<Void> saveMenu(@RequestBody SysMenu m) { service.saveMenu(m); return Result.success(); }

    @DeleteMapping("/menu/{id}")
    @RequiresPerm("sys:menu:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "DELETE", desc = "删除菜单")
    public Result<Void> deleteMenu(@PathVariable Long id) { service.deleteMenu(id); return Result.success(); }

    // ---------- 权限点管理 ----------
    @GetMapping("/permission/list")
    @RequiresPerm("sys:permission:list")
    public Result<List<SysPermission>> permList() { return Result.success(service.permList()); }

    @PostMapping("/permission")
    @RequiresPerm("sys:permission:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "CREATE", desc = "新增权限点")
    public Result<Void> savePerm(@RequestBody SysPermission p) { service.savePerm(p); return Result.success(); }

    @DeleteMapping("/permission/{id}")
    @RequiresPerm("sys:permission:list")
    @RequiresRole("ADMIN")
    @OperLog(module = "SYS", operType = "DELETE", desc = "删除权限点")
    public Result<Void> deletePerm(@PathVariable Long id) { service.deletePerm(id); return Result.success(); }

    // ---------- 登录日志 ----------
    @GetMapping("/login-log/page")
    @RequiresPerm("sys:loginlog:list")
    public Result<IPage<SysLoginLog>> loginLogPage(@RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "20") int size,
                                                   @RequestParam(required = false) String username,
                                                   @RequestParam(required = false) String result) {
        return Result.success(service.loginLogPage(page, size, username, result));
    }
}
