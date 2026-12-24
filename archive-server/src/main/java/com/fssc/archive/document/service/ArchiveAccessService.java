package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.PermDependency;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.sys.SysAdminService;



import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.framework.datasource.FsscDataSource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.fssc.archive.framework.tenant.TenantContext;

@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveAccessService {

    private final ArchiveAccessLogMapper archiveAccessLogMapper;
    /** 调阅申请前置档案状态守卫（DISPOSED 卷拒绝新申请） */
    private final OpArchiveMapper archiveCatalogMapper;
    private final AccountingSystemPort accounting;
    private final SysAdminService sysAdminService;
    /** 调阅申请单号（ARCHIVE_ACCESS 编号规则，前缀 JY） */
    private final AccountingSystemPort accountingNo;

    /**
     * 调阅类型词表：仅允许前端可渲染的 READ/VIEW/COPY。
     * 写入值必须属于该集合，读取时才能映射为对应文案。
     */
    static final Set<String> ACCESS_TYPES = Set.of("READ", "COPY", "VIEW");

    /** 调阅类型守卫：集外值直接拒绝，不静默替换为默认值。 */
    private static String assertAccessType(String accessType) {
        String v = accessType == null ? null : accessType.trim().toUpperCase();
        if (v == null || !ACCESS_TYPES.contains(v)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "调阅类型取值不在词表内: " + accessType + "，可选 " + new TreeSet<>(ACCESS_TYPES));
        }
        return v;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long requestAccess(Long archiveId, String accessType, String reason, Long requesterId,
                              String accessMedium) {
        // 写库前校验档案与申请理由，避免生成无效或字段不完整的调阅申请。
        if (archiveId == null || archiveId <= 0L) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择调阅档案");
        }
        if (reason == null || reason.trim().isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写申请理由");
        }
        // 已销毁（DISPOSED）的档案是最终状态、实体已不在 ⇒ 拒绝新调阅申请；
        // 与销毁事务内的级联关闭互为成对：前脚销毁的卷后脚也不能被新申请挂上。
        OpArchive arc = archiveCatalogMapper.selectById(archiveId);
        if (arc == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案不存在: " + archiveId);
        }
        if ("DISPOSED".equals(arc.getArchiveStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案已销毁，不可再申请调阅: " + archiveId);
        }
        accessType = assertAccessType(accessType);
        String medium = accessMedium == null ? "ELECTRONIC" : accessMedium.trim().toUpperCase();
        if (!Set.of("ELECTRONIC", "PHYSICAL").contains(medium)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅介质取值非法：" + accessMedium);
        }
        if ("PHYSICAL".equals(medium) && !"PAPER".equals(arc.getCarrierType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子档案不可申请实物调阅");
        }
        ArchiveAccessLog accessLog = new ArchiveAccessLog();
        accessLog.setArchiveId(archiveId);
        accessLog.setAccessType(accessType);
        accessLog.setAccessMedium(medium);
        accessLog.setAccessReason(reason);
        accessLog.setRequesterId(requesterId);
        accessLog.setApprovalStatus("PENDING");
        // 单号源重启后可能回退到已占用的号，撞 uk_archive_access_no 时换号重试
        for (int attempt = 1; ; attempt++) {
            accessLog.setId(null);
            accessLog.setAccessNo(nextAccessNo());
            try {
                archiveAccessLogMapper.insert(accessLog);
                break;
            } catch (DuplicateKeyException e) {
                if (attempt >= 5) {
                    throw e;
                }
                log.warn("调阅申请单号 {} 已被占用，换号重试（第 {} 次）", accessLog.getAccessNo(), attempt);
            }
        }

        // 调阅申请发起 FM03 凭证借阅审批流（FM_BORROW，借阅申请→共享主管复核→财务经理审批）
        try {
            accounting.startFlow(TenantContext.getTenantId(), "FM_BORROW", accessLog.getId(), userId(),
                    "档案调阅-" + archiveId);
        } catch (Exception ex) {
            log.error("调阅申请 {} 发起借阅审批失败: {}", accessLog.getId(), ex.getMessage(), ex);
            throw ex;  // 流程发起失败必须冒泡：静默降级会留下没有流程的孤儿单
        }

        log.info("申请档案调阅: accessLogId={}, archiveId={}, requesterId={}",
                accessLog.getId(), archiveId, requesterId);
        return accessLog.getId();
    }

    /** 当前登录用户（未登录返回 null，审批按候选组角色派单） */
    private Long userId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }

    /**
     * 调阅申请单号：走 ARCHIVE_ACCESS 编号规则（JY+yyyyMMdd+4 位流水）。
     * 规则缺失时退回时间戳单号——宁可单号形态不同，也不能让在途流程的单号为空
     * （biz_no 为空时待办列表查不到、全链路追溯断头）。
     */
    private String nextAccessNo() {
        try {
            String no = accountingNo.nextNumber(TenantContext.getTenantId(), "ARCHIVE_ACCESS");
            if (no != null && !no.isBlank()) {
                return no;
            }
            log.warn("调阅申请单号规则返回空值，回退时间戳单号");
            return "JY" + System.currentTimeMillis();
        } catch (Exception e) {
            log.warn("调阅申请单号规则缺失，回退时间戳单号: {}", e.getMessage());
            return "JY" + System.currentTimeMillis();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void approveAccess(Long accessLogId, Long approverId, boolean approved, String remark) {
        assertApproverCanList();
        ArchiveAccessLog accessLog = archiveAccessLogMapper.selectById(accessLogId);
        if (accessLog == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请不存在: " + accessLogId);
        }
        // 只有待审批单可签署：否则已批准/已驳回的单会被重复“批准”，审批人与审批时间被覆盖，时间线失真。
        if (!"PENDING".equals(accessLog.getApprovalStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "调阅申请当前状态为 " + accessLog.getApprovalStatus() + "，仅待审批的申请可签署");
        }
        // 职责分离：申请人与审批人必须是不同自然人，禁止自审自批
        if (approverId != null && approverId.equals(accessLog.getRequesterId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审批人不能是调阅申请人本人，请由他人审批");
        }
        // 驳回必须留原因：审批记录要能回答“为什么不让看”，空原因会让时间线只剩结论。
        String opinion = remark == null ? null : remark.trim();
        if (!approved && (opinion == null || opinion.isEmpty())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "驳回调阅申请必须填写驳回原因");
        }
        if (opinion != null && opinion.length() > 256) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审批意见不能超过 256 字");
        }
        accessLog.setApproverId(approverId);
        accessLog.setApprovalStatus(approved ? "APPROVED" : "REJECTED");
        accessLog.setApprovalRemark(opinion == null || opinion.isEmpty() ? null : opinion);
        accessLog.setApprovedAt(LocalDateTime.now());
        archiveAccessLogMapper.updateById(accessLog);
        log.info("审批调阅申请: accessLogId={}, approverId={}, approved={}, remark={}",
                accessLogId, approverId, approved, opinion);
    }

    @Transactional(rollbackFor = Exception.class)
    public void grantAccess(Long accessLogId) {
        assertApproverCanList();
        ArchiveAccessLog accessLog = archiveAccessLogMapper.selectById(accessLogId);
        if (accessLog == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请不存在: " + accessLogId);
        }
        if (!"APPROVED".equals(accessLog.getApprovalStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请未获批准: " + accessLogId);
        }
        // 授予是独立闸门：落 granted_at/granted_by，取阅端点按它放行；重复授予保留首次授予事实。
        if (accessLog.getGrantedAt() == null) {
            accessLog.setGrantedAt(LocalDateTime.now());
            accessLog.setGrantedBy(userId());
            archiveAccessLogMapper.updateById(accessLog);
        }
        log.info("授予访问: accessLogId={}, grantedBy={}", accessLogId, accessLog.getGrantedBy());
    }

    /**
     * 首次实际打开卷内文件时记录 {@code accessed_at}；已有值不覆盖，保留首次取阅审计事实。
     *
     * <p>{@link #grantAccess} 表示档案岗授予访问，本方法表示申请人实际取阅，两者均写入同一时间列。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void markAccessed(Long accessLogId) {
        ArchiveAccessLog accessLog = archiveAccessLogMapper.selectById(accessLogId);
        if (accessLog == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请不存在: " + accessLogId);
        }
        if (accessLog.getAccessedAt() != null) {
            return;
        }
        accessLog.setAccessedAt(LocalDateTime.now());
        archiveAccessLogMapper.updateById(accessLog);
        log.info("借阅取阅留痕: accessLogId={}, requesterId={}", accessLogId, accessLog.getRequesterId());
    }

    /**
     * 批准/授予都必须同时持有「调阅申请查看」{@code compliance:archiveaccess:list}。
     * 配置期已有拦截（查看是其余权限的前置，不能把查看设为无权），运行层是第二道：
     * 两个权限的持有人若没有交集，有 approve 的人列不出申请却仍能批准放行，
     * 等于在看不见台账的情况下开放档案访问。此处只做代码校验，不改动权限数据。
     */
    private void assertApproverCanList() {
        PermDependency
                .assertHolds(UserContext.get(), "compliance:archiveaccess:approve");
    }

    public ArchiveAccessLog getById(Long id) {
        ArchiveAccessLog accessLog = archiveAccessLogMapper.selectById(id);
        if (accessLog == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请不存在: " + id);
        }
        fillDisplayFields(List.of(accessLog));
        return accessLog;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        ArchiveAccessLog accessLog = archiveAccessLogMapper.selectById(id);
        if (accessLog == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请不存在: " + id);
        }
        // 留痕约束：已批准或已办理（有借阅交接单）的调阅记录不可物理删除，仅待审批/已驳回的申请可删。
        if (!"PENDING".equals(accessLog.getApprovalStatus())
                && !"REJECTED".equals(accessLog.getApprovalStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "调阅申请当前状态为 " + accessLog.getApprovalStatus() + "，已批准/已办理的调阅记录不可删除（须保留留痕）");
        }
        if (accessLog.getHandoverId() != null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请已关联借阅交接单，不可删除（须保留留痕）");
        }
        archiveAccessLogMapper.deleteById(id);
        log.info("删除调阅申请: id={}", id);
    }

    public List<ArchiveAccessLog> listByArchive(Long archiveId) {
        LambdaQueryWrapper<ArchiveAccessLog> qw = new LambdaQueryWrapper<>();
        qw.eq(ArchiveAccessLog::getArchiveId, archiveId)
                .orderByDesc(ArchiveAccessLog::getCreateTime);
        List<ArchiveAccessLog> rows = archiveAccessLogMapper.selectList(qw);
        fillDisplayFields(rows);
        return rows;
    }

    public List<ArchiveAccessLog> listMyRequests(Long requesterId) {
        LambdaQueryWrapper<ArchiveAccessLog> qw = new LambdaQueryWrapper<>();
        qw.eq(ArchiveAccessLog::getRequesterId, requesterId)
                .orderByDesc(ArchiveAccessLog::getCreateTime);
        List<ArchiveAccessLog> rows = archiveAccessLogMapper.selectList(qw);
        fillDisplayFields(rows);
        return rows;
    }

    public List<ArchiveAccessLog> listPendingApproval() {
        LambdaQueryWrapper<ArchiveAccessLog> qw = new LambdaQueryWrapper<>();
        qw.eq(ArchiveAccessLog::getApprovalStatus, "PENDING")
                .orderByAsc(ArchiveAccessLog::getCreateTime);
        // 本端点无分页入参，非分页查询必须给硬上限防无界载荷；需要翻页请走 pagePendingApproval。
        List<ArchiveAccessLog> rows = ArchiveDatabaseDialect.selectTop(archiveAccessLogMapper, qw, 200);
        fillDisplayFields(rows);
        return rows;
    }

    /** 待审批调阅申请分页（前端 server 模式用；原 listPendingApproval 保留兼容） */
    public PageResult<ArchiveAccessLog> pagePendingApproval(long pageNum, long pageSize) {
        return pageApproval("PENDING", pageNum, pageSize);
    }

    /**
     * 调阅审批分页按状态可查。
     * status 支持按值过滤，避免只返回待审时已批准/已驳回的调阅记录在界面不可见；
     * 传空或 ALL 返回全部，控制器默认给 PENDING 以保持既有调用方行为不变。
     */
    public PageResult<ArchiveAccessLog> pageApproval(String status, long pageNum, long pageSize) {
        return pageApproval(status, null, pageNum, pageSize);
    }

    /** 调阅审批分页 + 关键字检索：申请编号 / 调阅事由 / IP / 调阅方式。 */
    public PageResult<ArchiveAccessLog> pageApproval(String status, String keyword, long pageNum, long pageSize) {
        LambdaQueryWrapper<ArchiveAccessLog> qw = new LambdaQueryWrapper<>();
        String st = status == null ? "" : status.trim();
        if (!st.isEmpty() && !"ALL".equalsIgnoreCase(st)) {
            qw.eq(ArchiveAccessLog::getApprovalStatus, st.toUpperCase());
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            qw.and(w -> w.like(ArchiveAccessLog::getAccessNo, kw)
                    .or().like(ArchiveAccessLog::getAccessReason, kw)
                    .or().like(ArchiveAccessLog::getIpAddress, kw)
                    .or().like(ArchiveAccessLog::getAccessType, kw));
        }
        qw.orderByAsc(ArchiveAccessLog::getCreateTime);
        Page<ArchiveAccessLog> p = archiveAccessLogMapper.selectPage(Page.of(pageNum, pageSize), qw);
        fillDisplayFields(p.getRecords());
        return PageResult.of(p.getRecords(), p.getTotal(), pageNum, pageSize);
    }

    private void fillDisplayFields(List<ArchiveAccessLog> rows) {
        Set<Long> userIds = new HashSet<>();
        Set<Long> archiveIds = new HashSet<>();
        for (ArchiveAccessLog row : rows) {
            if (row.getRequesterId() != null) userIds.add(row.getRequesterId());
            if (row.getApproverId() != null) userIds.add(row.getApproverId());
            if (row.getArchiveId() != null) archiveIds.add(row.getArchiveId());
        }
        Map<Long, String> userNames = new HashMap<>(sysAdminService.displayNames(userIds));
        for (Long id : userIds) {
            if (!userNames.containsKey(id)) {
                String name = accounting.resolveUserName(TenantContext.getTenantId(), id);
                if (name != null) userNames.put(id, name);
            }
        }
        Map<Long, OpArchive> archives = archiveIds.isEmpty() ? Map.of()
                : archiveCatalogMapper.selectBatchIds(archiveIds).stream()
                        .collect(java.util.stream.Collectors.toMap(OpArchive::getId, archive -> archive));
        for (ArchiveAccessLog row : rows) {
            String requesterName = row.getRequesterId() == null ? null : userNames.get(row.getRequesterId());
            if (requesterName != null) {
                row.setRequesterUserName(requesterName);
                row.setRequesterName(requesterName);
            }
            row.setApproverName(row.getApproverId() == null ? null : userNames.get(row.getApproverId()));
            OpArchive archive = row.getArchiveId() == null ? null : archives.get(row.getArchiveId());
            if (archive != null) {
                row.setArchiveNo(archive.getArchiveNo());
                row.setArchiveTitle(archive.getTitle());
            }
        }
    }
}