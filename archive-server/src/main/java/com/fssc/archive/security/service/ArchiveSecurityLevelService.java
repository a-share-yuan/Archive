package com.fssc.archive.security.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.fssc.archive.auth.entity.SysUser;
import com.fssc.archive.auth.mapper.SysUserMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.security.entity.ArSecurityLevelChange;
import com.fssc.archive.security.mapper.ArSecurityLevelChangeMapper;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 密级（Security Level）服务。
 *
 * <p>四级密级 PUBLIC &lt; INTERNAL &lt; CONFIDENTIAL &lt; SECRET。用户密级决定可读上限：
 * 管理员与安全保密员、审计员可见全部；其他用户只读不高于自身密级的档案。
 * 密级调整只增记录、不物理删除，触发定密审计。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveSecurityLevelService {

    public static final String PUBLIC = "PUBLIC";
    public static final String INTERNAL = "INTERNAL";
    public static final String CONFIDENTIAL = "CONFIDENTIAL";
    public static final String SECRET = "SECRET";

    /** 有序字典：低 → 高。 */
    private static final Map<String, String> LEVELS = new LinkedHashMap<>();

    static {
        LEVELS.put(PUBLIC, "公开");
        LEVELS.put(INTERNAL, "内部");
        LEVELS.put(CONFIDENTIAL, "秘密");
        LEVELS.put(SECRET, "机密");
    }

    private final OpArchiveMapper archiveMapper;
    private final SysUserMapper sysUserMapper;
    private final ArSecurityLevelChangeMapper changeMapper;
    private final SysAdminService sysAdminService;

    public int rank(String level) {
        if (level == null || level.isBlank()) {
            return 2; // 历史数据默认 INTERNAL
        }
        int index = 0;
        for (String code : LEVELS.keySet()) {
            if (code.equalsIgnoreCase(level)) {
                return index + 1;
            }
            index++;
        }
        return 2;
    }

    public String normalize(String level) {
        if (level == null || level.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择密级");
        }
        for (String code : LEVELS.keySet()) {
            if (code.equalsIgnoreCase(level.trim())) {
                return code;
            }
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "不支持的密级：" + level);
    }

    public List<Map<String, Object>> dictionary() {
        List<Map<String, Object>> out = new ArrayList<>();
        int rank = 1;
        for (Map.Entry<String, String> entry : LEVELS.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", entry.getKey());
            item.put("name", entry.getValue());
            item.put("rank", rank++);
            out.add(item);
        }
        return out;
    }

    /** 当前用户可读的最高密级（1-4）。 */
    public int clearance() {
        LoginUser user = UserContext.get();
        if (user == null) {
            // 系统任务（定时归档等）不是匿名访客：按全量可读处理，否则内部级档案会在
            // “建卷后追加卷内件”这一步被判无权读取，任务半途失败留下空卷。
            return UserContext.isSystemMode() ? 4 : 1;
        }
        if (user.isAdmin()) {
            return 4;
        }
        Set<String> roles = user.getRoles() == null ? Set.of() : user.getRoles();
        if (roles.contains("ADMIN") || roles.contains("SECURITY_OFFICER")
                || roles.contains("SECURITY_AUDITOR") || roles.contains("ARCHIVE_AUDITOR")) {
            return 4;
        }
        SysUser dbUser = user.getUserId() == null ? null : sysUserMapper.selectById(user.getUserId());
        return dbUser == null ? 2 : rank(dbUser.getSecurityLevel());
    }

    /** 读单卷时校验密级。 */
    public void assertReadable(OpArchive archive) {
        if (archive == null) {
            return;
        }
        if (rank(archive.getSecurityLevel()) > clearance()) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "无权查看该密级档案（" + labelOf(archive.getSecurityLevel()) + "），请联系安全保密员");
        }
    }

    /** 只判断可读，不抛异常（用于全文检索等需静默过滤的场景）。 */
    public boolean readable(OpArchive archive) {
        return archive == null || rank(archive.getSecurityLevel()) <= clearance();
    }

    /** 列表/检索/统计统一叠加可读范围。 */
    public <T> void applyReadableScope(LambdaQueryWrapper<T> qw, SFunction<T, String> column) {
        if (clearance() >= 4) {
            return;
        }
        qw.in(column, readableCodes());
    }

    /** 可读密级码；全量可读时返回 null，调用方不做过滤。 */
    public List<String> readableCodesOrNull() {
        return clearance() >= 4 ? null : readableCodes();
    }

    /** 调整档案密级：仅管理员/安全保密员，必须填写原因。 */
    @Transactional(rollbackFor = Exception.class)
    public void updateArchiveLevel(Long archiveId, String level, String reason) {
        assertManage();
        if (reason == null || reason.trim().length() < 5) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调整密级必须填写原因（至少 5 个字）");
        }
        String target = normalize(level);
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案不存在：" + archiveId);
        }
        String from = levelOrInternal(archive.getSecurityLevel());
        if (from.equals(target)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "密级未变化");
        }
        archive.setSecurityLevel(target);
        archiveMapper.updateById(archive);

        ArSecurityLevelChange change = new ArSecurityLevelChange();
        change.setArchiveId(archiveId);
        change.setFromLevel(from);
        change.setToLevel(target);
        change.setReason(reason.trim());
        change.setOperatorId(UserContext.get() == null ? null : UserContext.get().getUserId());
        change.setCreatedAt(LocalDateTime.now());
        changeMapper.insert(change);
        log.info("[密级] 档案 {} 密级 {} → {}，原因：{}", archive.getArchiveNo(), from, target, reason);
    }

    /** 调整用户密级：仅管理员/安全保密员。 */
    @Transactional(rollbackFor = Exception.class)
    public void updateUserLevel(Long userId, String level) {
        assertManage();
        String target = normalize(level);
        SysUser user = userId == null ? null : sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "用户不存在：" + userId);
        }
        user.setSecurityLevel(target);
        user.setUpdateTime(LocalDateTime.now());
        sysUserMapper.updateById(user);
        log.info("[密级] 用户 {} 密级调整为 {}", user.getUsername(), target);
    }

    /** 密级变更历史。 */
    public List<ArSecurityLevelChange> changes(Long archiveId) {
        List<ArSecurityLevelChange> rows = changeMapper.selectList(new LambdaQueryWrapper<ArSecurityLevelChange>()
                .eq(ArSecurityLevelChange::getArchiveId, archiveId)
                .orderByDesc(ArSecurityLevelChange::getId));
        Set<Long> operatorIds = rows.stream().map(ArSecurityLevelChange::getOperatorId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = sysAdminService.displayNames(operatorIds);
        OpArchive archive = archiveMapper.selectById(archiveId);
        for (ArSecurityLevelChange row : rows) {
            row.setOperatorName(row.getOperatorId() == null ? null : names.get(row.getOperatorId()));
            row.setArchiveNo(archive == null ? null : archive.getArchiveNo());
        }
        return rows;
    }

    public String labelOf(String level) {
        return LEVELS.getOrDefault(levelOrInternal(level), level);
    }

    private List<String> readableCodes() {
        int clearance = clearance();
        List<String> codes = new ArrayList<>();
        int index = 1;
        for (String code : LEVELS.keySet()) {
            if (index++ <= clearance) {
                codes.add(code);
            }
        }
        return codes;
    }

    private String levelOrInternal(String level) {
        return level == null || level.isBlank() ? INTERNAL : level.toUpperCase();
    }

    private void assertManage() {
        LoginUser user = UserContext.getRequired();
        Set<String> roles = user.getRoles() == null ? Set.of() : user.getRoles();
        boolean roleOk = user.isAdmin() || roles.contains("ADMIN") || roles.contains("SECURITY_OFFICER");
        if (!roleOk && !user.hasPerm("compliance:archive:security")) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅管理员或安全保密员可调整密级");
        }
    }
}
