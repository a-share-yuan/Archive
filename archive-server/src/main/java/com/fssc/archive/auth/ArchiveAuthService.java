package com.fssc.archive.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.auth.dto.LoginResponse;
import com.fssc.archive.auth.entity.*;
import com.fssc.archive.auth.mapper.*;
import com.fssc.archive.auth.service.ArchivePermissionService;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.common.enums.SubjectType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 档案系统认证服务。
 *
 * <p>口令比对一律 BCrypt；失败原子计数达阈值锁定；成功后清零并升级历史明文行。
 * 口令策略（长度/复杂度/历史不复用/有效期）读 sys_security_config 热生效。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveAuthService {
    private final SysUserMapper userMapper;
    private final SysLoginLogMapper loginLogMapper;
    private final SysPasswordHistoryMapper historyMapper;
    private final ArchivePasswordService passwordService;
    private final SecurityConfigService config;
    private final ArchivePermissionService permService;

    /** 校验账号口令；失败返回 null（不区分用户不存在/口令错误，防账号枚举）。 */
    public SysUser authenticate(String username, String password) {
        if (username == null || password == null) return null;
        SysUser u = userMapper.selectByUsername(username);
        if (u == null) return null;
        if ("DISABLED".equalsIgnoreCase(u.getStatus())) {
            log.warn("[档案认证] 账号 {} 已禁用，拒绝登录", username);
            return null;
        }
        String stored = u.getPasswordHash();
        if (stored == null || stored.isEmpty()) return null;
        if (passwordService.isEncoded(stored)) {
            return passwordService.matches(password, stored) ? u : null;
        }
        // 历史明文行：定时安全比较，通过后透明升级为 BCrypt
        if (!constantTimeEquals(password, stored)) return null;
        String upgraded = passwordService.encode(password);
        try { userMapper.updatePasswordHash(u.getId(), upgraded); u.setPasswordHash(upgraded); }
        catch (RuntimeException e) { log.error("[档案认证] 明文口令升级失败 userId={}: {}", u.getId(), e.getMessage()); }
        return u;
    }

    /** 按用户名查找（Controller 前置锁定检查用）。 */
    public SysUser findByUsername(String username) {
        return userMapper.selectByUsername(username);
    }

    /** 是否被锁定。 */
    public boolean isLocked(SysUser u) {
        return u.getLockedUntil() != null && LocalDateTime.now().isBefore(u.getLockedUntil());
    }

    /** 记录失败次数（原子），返回本次是否触发锁定。 */
    public boolean recordFailure(SysUser u) {
        int before = u.getFailCount() == null ? 0 : u.getFailCount();
        int threshold = config.getInt(SecurityConfigService.KEY_LOCK_THRESHOLD, 5);
        int minutes = config.getInt(SecurityConfigService.KEY_LOCK_MINUTES, 30);
        userMapper.recordFailure(u.getId(), threshold, LocalDateTime.now().plusMinutes(minutes));
        return before + 1 >= threshold;
    }

    /** 成功：清零失败计数并解锁。 */
    public void recordSuccess(SysUser u) {
        userMapper.recordSuccess(u.getId());
    }

    /** 写登录日志。 */
    public void log(String username, String ip, String result, String message) {
        SysLoginLog row = new SysLoginLog();
        row.setUsername(username);
        row.setIp(ip);
        row.setResult(result);
        row.setMessage(message);
        row.setCreateTime(LocalDateTime.now());
        loginLogMapper.insert(row);
    }

    /** 登录足迹。 */
    public void recordLogin(Long userId) {
        try { userMapper.updateLastLogin(userId, LocalDateTime.now()); }
        catch (RuntimeException e) { log.warn("[档案认证] 记录登录足迹失败: {}", e.getMessage()); }
    }

    /** 构造登录用户（供 JWT 签发）。 */
    public LoginUser buildLoginUser(SysUser u) {
        LoginUser user = new LoginUser();
        user.setUserId(u.getId());
        user.setTenantId(u.getTenantId() == null ? 1L : u.getTenantId());
        user.setUsername(u.getUsername());
        user.setRealName(u.getRealName());
        user.setSubjectType(SubjectType.TENANT);
        user.setDataScope(u.getDataScope() == null ? 1 : u.getDataScope());
        user.setCompanyId(u.getCompanyId());
        user.setDeptId(u.getDeptId());
        user.setRoles(permService.rolesOf(u.getUsername()));
        user.setPerms(permService.effectivePerms(u.getUsername()));
        user.setFeatures(permService.featuresOf(u.getUsername()));
        user.setLoginAt(System.currentTimeMillis());
        return user;
    }

    /** 登录响应用户信息（roles/menus/perms 下发前端）。 */
    public LoginResponse.UserInfo buildUserInfo(SysUser u) {
        String un = u.getUsername();
        Set<String> perms = permService.effectivePerms(un);
        List<String> permList = new ArrayList<>(perms);
        // BCP 前端 can() 认 '*' 通配
        if (permList.contains(ArchivePermissionService.ALL_PERMS)) permList.add("*");
        Map<String, Object> sec = new LinkedHashMap<>();
        int daysLeft = pwdDaysLeft(u);
        sec.put("pwdExpired", daysLeft < 0);
        sec.put("pwdDaysLeft", daysLeft);
        sec.put("pwdRemind", daysLeft >= 0 && daysLeft <= config.getInt(SecurityConfigService.KEY_PWD_REMIND, 7));
        return new LoginResponse.UserInfo(
                u.getId(), un, u.getRealName(),
                u.getTenantId() == null ? 1L : u.getTenantId(), u.getCompanyId(),
                // 历史行该列为空时按 rank(null)=INTERNAL 返回 INTERNAL，前端拿到的不是 null
                u.getSecurityLevel() == null || u.getSecurityLevel().isBlank()
                        ? "INTERNAL" : u.getSecurityLevel(),
                new ArrayList<>(permService.rolesOf(un)),
                new ArrayList<>(permService.visibleMenus(un)),
                permList, sec);
    }

    /** 修改本人口令。 */
    public void changePassword(Long userId, String oldPwd, String newPwd) {
        SysUser u = userMapper.selectById(userId);
        if (u == null) throw new AuthException("用户不存在");
        if (authenticate(u.getUsername(), oldPwd) == null) throw new AuthException("原密码不正确");
        validateNewPassword(u.getUsername(), newPwd);
        String hash = passwordService.encode(newPwd);
        userMapper.updatePasswordHashWithTime(userId, hash);
        onPasswordChanged(userId, u.getUsername(), u.getPasswordHash());
        log.info("[档案认证] 账号 {} 口令已修改", u.getUsername());
    }

    /** 管理员重置口令。 */
    public void resetPassword(Long userId, String newPwd) {
        SysUser u = userMapper.selectById(userId);
        if (u == null) throw new AuthException("用户不存在");
        validateNewPassword(u.getUsername(), newPwd);
        String hash = passwordService.encode(newPwd);
        userMapper.updatePasswordHashWithTime(userId, hash);
        onPasswordChanged(userId, u.getUsername(), u.getPasswordHash());
    }

    /** 新口令策略校验（长度/复杂度/历史 N 次不复用）。 */
    public void validateNewPassword(String username, String raw) {
        if (raw == null || raw.isEmpty()) throw new IllegalArgumentException("新密码不能为空");
        int min = config.getInt(SecurityConfigService.KEY_PWD_MIN, 10);
        int max = config.getInt(SecurityConfigService.KEY_PWD_MAX, 32);
        if (raw.length() < min || raw.length() > max)
            throw new IllegalArgumentException("密码长度须在 " + min + "~" + max + " 位之间");
        if (config.getBool(SecurityConfigService.KEY_PWD_COMPLEX, true)) {
            if (!raw.matches(".*[a-z].*") || !raw.matches(".*[A-Z].*")
                    || !raw.matches(".*\\d.*") || !raw.matches(".*[^a-zA-Z0-9].*"))
                throw new IllegalArgumentException("密码须包含大写字母、小写字母、数字和特殊符号");
        }
        int histN = config.getInt(SecurityConfigService.KEY_PWD_HISTORY, 5);
        if (histN > 0) {
            Page<String> page = Page.of(1, histN);
            page.setSearchCount(false);
            for (String h : historyMapper.recentHashes(username, page)) {
                if (passwordService.matches(raw, h))
                    throw new IllegalArgumentException("新密码不能与最近 " + histN + " 次用过的密码相同");
            }
        }
    }

    /** 口令变更后写历史。 */
    public void onPasswordChanged(Long userId, String username, String oldHash) {
        if (oldHash != null) {
            SysPasswordHistory h = new SysPasswordHistory();
            h.setUsername(username);
            h.setPasswordHash(oldHash);
            h.setCreateTime(LocalDateTime.now());
            historyMapper.insert(h);
        }
        userMapper.recordSuccess(userId);
    }

    /** 口令剩余天数（NULL=不追溯，按未过期）。 */
    private int pwdDaysLeft(SysUser u) {
        if (u.getPwdUpdatedTime() == null) return 9999;
        int expire = config.getInt(SecurityConfigService.KEY_PWD_EXPIRE, 90);
        long days = java.time.temporal.ChronoUnit.DAYS.between(u.getPwdUpdatedTime(), LocalDateTime.now());
        return (int) (expire - days);
    }

    private boolean constantTimeEquals(String a, String b) {
        byte[] x = a.getBytes(StandardCharsets.UTF_8);
        byte[] y = b.getBytes(StandardCharsets.UTF_8);
        if (x.length != y.length) return false;
        return MessageDigest.isEqual(x, y);
    }
}
