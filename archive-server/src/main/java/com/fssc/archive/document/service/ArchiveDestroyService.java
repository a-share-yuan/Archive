package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.ArArchiveAppraisal;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.mapper.ArArchiveAppraisalMapper;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.lifecycle.service.ArchiveLifecycleService;
import com.fssc.archive.lifecycle.service.ArchiveSupervisionService;
import com.fssc.archive.sys.SysAdminService;

import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import com.fssc.archive.framework.tenant.TenantContext;

@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveDestroyService {

    private static final String DESTROY = "DESTROY";
    private static final String RETAIN = "RETAIN";

    private final ArchiveDestroyApprovalMapper archiveDestroyApprovalMapper;
    private final ArArchiveAppraisalMapper appraisalMapper;
    private final OpArchiveMapper archiveCatalogMapper;
    /** 销毁事务内级联关闭该卷仍挂起的调阅申请（置 REJECTED＋原因） */
    private final ArchiveAccessLogMapper archiveAccessLogMapper;
    private final ArHandoverMapper handoverMapper;
    private final ArchiveSupervisionService supervisionService;
    private final ArchiveLifecycleService lifecycleService;
    private final ObjectMapper objectMapper;
    private final AccountingSystemPort accountingNo;
    private final AccountingSystemPort accounting;
    private final SysAdminService sysAdminService;

    @Transactional(rollbackFor = Exception.class)
    public ArArchiveAppraisal appraise(Long archiveId, String decision, String opinion, Integer extendYears) {
        OpArchive archive = archiveCatalogMapper.selectOne(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getId, archiveId).last("FOR UPDATE"));
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案不存在: " + archiveId);
        }
        if ("DISPOSED".equals(archive.getArchiveStatus()) || "DESTROYED".equals(archive.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已销毁档案不可重新研判");
        }
        if (hasOutstandingBorrow(archiveId)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案尚有未归还的实物交接单，暂不可研判");
        }
        LocalDate today = LocalDate.now();
        if (archive.getDestroyDate() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案未设置到期销毁日期，不可研判");
        }
        if (archive.getDestroyDate().isAfter(today)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "档案保管期至 " + archive.getDestroyDate() + " 尚未届满，不可提前研判");
        }
        String conclusion = decision == null ? "" : decision.trim().toUpperCase(Locale.ROOT);
        if (!Set.of(DESTROY, RETAIN).contains(conclusion)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择销毁或续存结论");
        }
        if (opinion == null || opinion.isBlank() || opinion.trim().length() > 1000) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写不超过 1000 字的价值研判意见");
        }
        int years = RETAIN.equals(conclusion) ? (extendYears == null ? 0 : extendYears) : 0;
        if (RETAIN.equals(conclusion) && (years < 1 || years > 30)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "续存年限须在 1 至 30 年之间");
        }
        LocalDate newDestroyDate = RETAIN.equals(conclusion)
                ? archive.getDestroyDate().plusYears(years) : archive.getDestroyDate();
        ArArchiveAppraisal appraisal = new ArArchiveAppraisal();
        appraisal.setArchiveId(archiveId);
        appraisal.setDecision(conclusion);
        appraisal.setOpinion(opinion.trim());
        appraisal.setExtendYears(RETAIN.equals(conclusion) ? years : null);
        appraisal.setOldDestroyDate(archive.getDestroyDate());
        appraisal.setNewDestroyDate(newDestroyDate);
        appraisal.setOperatorId(UserContext.getRequired().getUserId());
        for (int attempt = 1; ; attempt++) {
            appraisal.setId(null);
            appraisal.setAppraisalNo(nextAppraisalNo());
            try {
                appraisalMapper.insert(appraisal);
                break;
            } catch (DuplicateKeyException e) {
                if (attempt >= 5) throw e;
            }
        }
        if (RETAIN.equals(conclusion)) {
            archive.setDestroyDate(newDestroyDate);
            archiveCatalogMapper.updateById(archive);
            cancelActiveDestroyRequests(archiveId, appraisal.getAppraisalNo());
            if (ArchiveLifecycleService.DISPOSING.equals(archive.getLifecycleStage())) {
                lifecycleService.advance(archiveId, ArchiveLifecycleService.SHELVED,
                        "价值研判续存 " + appraisal.getAppraisalNo());
            }
        }
        log.info("价值研判: archiveId={}, no={}, decision={}, destroyDate={}",
                archiveId, appraisal.getAppraisalNo(), conclusion, newDestroyDate);
        return appraisal;
    }

    public List<ArArchiveAppraisal> listAppraisals(Long archiveId) {
        List<ArArchiveAppraisal> rows = appraisalMapper.selectList(new LambdaQueryWrapper<ArArchiveAppraisal>()
                .eq(ArArchiveAppraisal::getArchiveId, archiveId)
                .orderByDesc(ArArchiveAppraisal::getId));
        if (rows.isEmpty()) return rows;
        Set<Long> userIds = rows.stream().map(ArArchiveAppraisal::getOperatorId)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<Long, String> names = sysAdminService.displayNames(userIds);
        OpArchive archive = archiveCatalogMapper.selectById(archiveId);
        for (ArArchiveAppraisal row : rows) {
            row.setOperatorName(names.get(row.getOperatorId()));
            if (archive != null) {
                row.setArchiveNo(archive.getArchiveNo());
                row.setArchiveTitle(archive.getTitle());
            }
        }
        return rows;
    }

    private void cancelActiveDestroyRequests(Long archiveId, String appraisalNo) {
        List<ArchiveDestroyApproval> active = archiveDestroyApprovalMapper.selectList(
                new LambdaQueryWrapper<ArchiveDestroyApproval>()
                        .in(ArchiveDestroyApproval::getApprovalStatus, List.of("PENDING", "APPROVED"))
                        .isNull(ArchiveDestroyApproval::getDestroyedAt));
        for (ArchiveDestroyApproval approval : active) {
            if (readArchiveIds(approval.getArchiveIds()).contains(archiveId)) {
                approval.setApprovalStatus("REJECTED");
                approval.setApprovedAt(LocalDateTime.now());
                approval.setDestroyReason(approval.getDestroyReason() + "；价值研判续存，申请作废（" + appraisalNo + "）");
                archiveDestroyApprovalMapper.updateById(approval);
            }
        }
    }

    private boolean hasOutstandingBorrow(Long archiveId) {
        Long count = handoverMapper.selectCount(new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getArchiveId, archiveId)
                .eq(ArHandover::getAction, "BORROW")
                .in(ArHandover::getStatus, List.of("PENDING", "APPROVED", "OVERDUE")));
        return count != null && count > 0;
    }

    private String nextAppraisalNo() {
        return "AP" + LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
    }

    private List<Long> readArchiveIds(String json) {
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, Long.class));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "档案ID反序列化失败");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createDestroyRequest(List<Long> archiveIds, String reason, Long applicantId) {
        // 必填守卫（与前端 ARCHIVE_DESTROY 登记表同一规则）：销毁理由是审批与追溯的唯一依据，
        // 控制器把缺失值兜成空串会写出无意义的申请单。
        if (reason == null || reason.trim().isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写销毁理由");
        }
        // 销毁前强校验：待销毁档案必须全部已到期且在库（未到期禁止进入销毁流程）
        assertAllExpired(archiveIds);
        // 阶段前置：销毁只能从“已入柜在架”发起。直接调 advance 抛的是
        // “非法阶段跃迁：SUBMITTED → DISPOSING”，业务人员读不懂，改为可行动提示。
        assertShelvedForDestroy(archiveIds);
        ArchiveDestroyApproval approval = new ArchiveDestroyApproval();
        approval.setDestroyReason(reason);
        approval.setApplicantId(applicantId);
        approval.setApprovalStatus("PENDING");
        try {
            approval.setArchiveIds(objectMapper.writeValueAsString(archiveIds));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "档案ID序列化失败");
        }
        // 单号源重启后可能回退到已占用的号，撞 uk_destroy_code 时换号重试
        for (int attempt = 1; ; attempt++) {
            approval.setId(null);
            approval.setDestroyCode(nextDestroyCode());
            try {
                archiveDestroyApprovalMapper.insert(approval);
                break;
            } catch (DuplicateKeyException e) {
                if (attempt >= 5) {
                    throw e;
                }
                log.warn("销毁申请单号 {} 已被占用，换号重试（第 {} 次）", approval.getDestroyCode(), attempt);
            }
        }
        for (Long archiveId : archiveIds) {
            lifecycleService.advance(archiveId, ArchiveLifecycleService.DISPOSING,
                    "发起销毁申请 " + approval.getDestroyCode());
        }

        // 销毁申请发起 FM04 凭证销毁审批流（FM_DESTROY，销毁申请→共享主管复核→财务总监→总裁）
        try {
            accounting.startFlow(TenantContext.getTenantId(), "FM_DESTROY", approval.getId(), userId(),
                    "档案销毁-" + approval.getDestroyCode());
        } catch (Exception ex) {
            log.error("销毁申请 {} 发起审批失败: {}", approval.getId(), ex.getMessage(), ex);
            throw ex;  // 流程发起失败必须抛出去，不能静默降级成没有流程的孤儿单
        }

        log.info("创建销毁申请: destroyId={}, archiveIds={}, applicantId={}",
                approval.getId(), archiveIds, applicantId);
        return approval.getId();
    }

    /** 当前登录用户（未登录返回 null，审批按候选组角色派单） */
    private Long userId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }

    /**
     * 销毁审批：双人复核双签。
     *
     * <p>档案销毁不可逆且需永久记录，按《会计档案管理办法》要求双人复核：
     * 第一人签署通过 → 状态仍为 PENDING（待第二人复核）；第二人（须为不同人）通过 → APPROVED。
     * 任一人否决 → 直接 REJECTED，流程终止。同一人不能完成双签，防止自签自审。
     */
    @Transactional(rollbackFor = Exception.class)
    public void approveDestroy(Long destroyId, Long approverId, boolean approved) {
        approveDestroy(destroyId, approverId, approved, null);
    }

    /**
     * 销毁审批（带驳回原因）。
     *
     * <p>驳回必须写原因（≥5 字）：审批时间线要能回答“为什么不让销毁”，
     * 只有结论没有依据的记录无法支撑事后复核。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void approveDestroy(Long destroyId, Long approverId, boolean approved, String remark) {
        ArchiveDestroyApproval approval = archiveDestroyApprovalMapper.selectById(destroyId);
        if (approval == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁申请不存在: " + destroyId);
        }
        if (!"PENDING".equals(approval.getApprovalStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "该销毁申请已结束（" + approval.getApprovalStatus() + "），不可再签署: " + destroyId);
        }
        if (approverId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "签署人不能为空");
        }
        // 职责分离：销毁申请人不能兼任复核人（手册口径：申请人（27）不签署；与调阅审批同一条尺）。
        if (approval.getApplicantId() != null && approverId.equals(approval.getApplicantId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁审批人不能是销毁申请人本人，请由他人复核");
        }
        String opinion = remark == null ? null : remark.trim();
        if (!approved && (opinion == null || opinion.length() < 5)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "驳回销毁申请必须填写驳回原因（至少 5 个字）");
        }
        if (opinion != null && opinion.length() > 500) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审批意见不能超过 500 字");
        }
        if (approved) {
            assertAllExpired(readArchiveIds(approval.getArchiveIds()));
        }
        if (!approved) {
            // 任一人否决即终止
            approval.setApprovalStatus("REJECTED");
            if (approval.getApproverId() == null) {
                approval.setApproverId(approverId);
            } else {
                approval.setSecondApproverId(approverId);
            }
            approval.setApprovedAt(LocalDateTime.now());
            approval.setRejectReason(opinion);
            archiveDestroyApprovalMapper.updateById(approval);
            // 驳回后把仍在“销毁鉴定中”的卷退回在架：设计矩阵 DISPOSING→SHELVED（驳回），
            // 不回退的话卷卡在 DISPOSING（借阅/再次申请销毁都以 SHELVED 为前提）。
            releaseDisposingAfterReject(destroyId);
            log.info("销毁申请被否决: destroyId={}, approverId={}, reason={}", destroyId, approverId, opinion);
            return;
        }
        // 通过：第一签 / 第二签
        if (approval.getApproverId() == null) {
            approval.setApproverId(approverId);
            approval.setApprovedAt(LocalDateTime.now());
            log.info("销毁申请第一签完成，待第二人复核: destroyId={}, approverId={}", destroyId, approverId);
        } else if (approverId.equals(approval.getApproverId())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "双签要求两名不同复核人，当前签署人与第一审批人相同: " + approverId);
        } else {
            approval.setSecondApproverId(approverId);
            approval.setSecondApprovedAt(LocalDateTime.now());
            approval.setApprovalStatus("APPROVED");
            log.info("销毁申请双签完成: destroyId={}, 第一审批人={}, 第二复核人={}",
                    destroyId, approval.getApproverId(), approverId);
        }
        archiveDestroyApprovalMapper.updateById(approval);
    }

    /**
     * 销毁申请被驳回（双签驳回 / 流程终审驳回）后的阶段收尾：
     * 把申请涉及的、仍停在 {@code DISPOSING} 的卷退回 {@code SHELVED}（设计矩阵 DISPOSING → SHELVED）。
     *
     * <p>申请创建时即推进 DISPOSING，若驳回后不回退，卷会一直停在「销毁鉴定中」——
     * 借阅（要求 SHELVED）与再次发起销毁（要求 SHELVED/IN_USE）都会被挡。
     * 双签驳回与流程终审驳回两处共用本方法，幂等：已不在 DISPOSING 的卷跳过。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void releaseDisposingAfterReject(Long destroyId) {
        ArchiveDestroyApproval approval = archiveDestroyApprovalMapper.selectById(destroyId);
        if (approval == null) {
            return;
        }
        for (Long archiveId : readArchiveIds(approval.getArchiveIds())) {
            OpArchive a = archiveCatalogMapper.selectById(archiveId);
            if (a != null && ArchiveLifecycleService.DISPOSING.equals(a.getLifecycleStage())) {
                lifecycleService.advance(archiveId, ArchiveLifecycleService.SHELVED,
                        "销毁申请驳回 " + approval.getDestroyCode());
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void executeDestroy(Long destroyId) {
        ArchiveDestroyApproval approval = archiveDestroyApprovalMapper.selectById(destroyId);
        if (approval == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁申请不存在: " + destroyId);
        }
        if (!"APPROVED".equals(approval.getApprovalStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁申请未获批准: " + destroyId);
        }
        if (approval.getSecondApproverId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "销毁须双人复核完成，缺第二复核人: " + destroyId);
        }
        if (!supervisionService.isReceiptComplete(destroyId)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "销毁前置未齐备，缺：" + String.join("、", supervisionService.receiptIssues(destroyId)));
        }

        List<Long> archiveIds = readArchiveIds(approval.getArchiveIds());
        // 执行前复校验：审批期间若档案被延期或改为续存，仍禁止销毁
        assertAllExpired(archiveIds);

        approval.setDestroyedAt(LocalDateTime.now());
        archiveDestroyApprovalMapper.updateById(approval);

        for (Long archiveId : archiveIds) {
            OpArchive archive = archiveCatalogMapper.selectById(archiveId);
            if (archive != null) {
                archive.setArchiveStatus("DISPOSED");
                // 两列由同一处、按同一映射写（本方法就是"同源"的样板，其余写入位置已并入此规则）
                archive.setStatus(ArchiveService.dispositionOf(archive.getArchiveStatus()));
                archive.setDestroyedAt(LocalDateTime.now());
                // 销毁是独立最终状态，完整性列使用“不适用”专用值。
                archive.setIntegrityStatus("NOT_APPLICABLE");
                archiveCatalogMapper.updateById(archive);
                if (!ArchiveLifecycleService.DISPOSING.equals(archive.getLifecycleStage())) {
                    lifecycleService.advance(archiveId, ArchiveLifecycleService.DISPOSING,
                            "执行销毁 " + approval.getDestroyCode());
                }
                lifecycleService.advance(archiveId, ArchiveLifecycleService.DISPOSED,
                        "执行销毁 " + approval.getDestroyCode());
                // 销毁不可逆 ⇒ 同事务级联关闭该卷仍挂起的调阅申请（REJECTED＋原因），
                // 不让申请悬空等一个已不存在的实体。
                closePendingAccessRequests(archiveId, LocalDateTime.now());
            }
        }
        log.info("执行销毁: destroyId={}, archiveIds={}", destroyId, archiveIds);
    }

    /**
     * 销毁事务的级联关闭环节——该卷 PENDING 调阅一律置 REJECTED，
     * 并在原因列追加级联关闭备注（记录不删行，事后可查"为什么被关"）。
     */
    private void closePendingAccessRequests(Long archiveId, LocalDateTime closedAt) {
        List<ArchiveAccessLog> pendings = archiveAccessLogMapper.selectList(new LambdaQueryWrapper<ArchiveAccessLog>()
                .eq(ArchiveAccessLog::getArchiveId, archiveId)
                .eq(ArchiveAccessLog::getApprovalStatus, "PENDING"));
        for (ArchiveAccessLog al : pendings) {
            al.setApprovalStatus("REJECTED");
            al.setAccessReason((al.getAccessReason() == null || al.getAccessReason().isEmpty() ? "" : al.getAccessReason() + "；")
                    + "档案已销毁，级联关闭");
            al.setApprovedAt(closedAt);
            archiveAccessLogMapper.updateById(al);
        }
        if (!pendings.isEmpty()) {
            log.info("销毁级联关闭调阅申请: archiveId={}, closed={}", archiveId, pendings.size());
        }
    }

    /**
     * 销毁强校验（合规红线）：待销毁档案必须"全部已到期"且仍为在库已归档状态。
     *
     * <p>《会计档案管理办法》规定保管期满方可销毁。executeDestroy 只校验审批状态
     * APPROVED 而不校验 destroyDate，就有"未到期档案被合法销毁"的合规风险；
     * createDestroyRequest 同样无任何到期校验。故申请与执行两处均加本校验，
     * 执行侧复校验另可防"申请时已到期、审批期间被延期"的绕过路径。
     */
    private void assertAllExpired(List<Long> archiveIds) {
        if (archiveIds == null || archiveIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "待销毁档案列表不能为空");
        }
        LocalDate today = LocalDate.now();
        for (Long id : archiveIds) {
            OpArchive a = archiveCatalogMapper.selectOne(new LambdaQueryWrapper<OpArchive>()
                    .eq(OpArchive::getId, id).last("FOR UPDATE"));
            if (a == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案不存在: " + id);
            }
            String no = a.getArchiveNo() == null ? String.valueOf(id) : a.getArchiveNo();
            if ("DESTROYED".equals(a.getStatus()) || "DISPOSED".equals(a.getArchiveStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案 " + no + " 已销毁，不可重复处理");
            }
            if (hasOutstandingBorrow(id)) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案 " + no + " 尚有未归还的实物交接单，不得申请或执行销毁");
            }
            if (a.getDestroyDate() == null) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案 " + no + " 未设置到期销毁日期，禁止销毁");
            }
            if (a.getDestroyDate().isAfter(today)) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案 " + no + " 保管期至 " + a.getDestroyDate() + " 尚未届满，禁止提前销毁");
            }
            ArArchiveAppraisal appraisal = ArchiveDatabaseDialect.selectFirst(appraisalMapper,
                    new LambdaQueryWrapper<ArArchiveAppraisal>()
                            .eq(ArArchiveAppraisal::getArchiveId, id)
                            .orderByDesc(ArArchiveAppraisal::getId));
            if (appraisal == null) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案 " + no + " 尚未完成到期价值研判，请先填写意见并选择销毁或续存");
            }
            if (!DESTROY.equals(appraisal.getDecision())) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案 " + no + " 最新价值研判结论为续存，禁止申请或执行销毁");
            }
        }
    }

    /**
     * 销毁阶段前置：只有“已入柜在架 / 利用中”的案卷能进入销毁鉴定。
     * 未归档入柜的卷先提示业务动作，而不是把状态机跃迁异常抛给业务人员。
     */
    private void assertShelvedForDestroy(List<Long> archiveIds) {
        for (Long id : archiveIds) {
            OpArchive a = archiveCatalogMapper.selectById(id);
            if (a == null) {
                continue; // 存在性由 assertAllExpired 统一给出
            }
            String stage = a.getLifecycleStage() == null ? ArchiveLifecycleService.SUBMITTED : a.getLifecycleStage();
            if (!ArchiveLifecycleService.SHELVED.equals(stage) && !ArchiveLifecycleService.IN_USE.equals(stage)) {
                String no = a.getArchiveNo() == null ? String.valueOf(id) : a.getArchiveNo();
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案 " + no + " 尚未完成归档入柜（当前阶段："
                                + ArchiveLifecycleService.stageLabel(stage)
                                + "），不能申请销毁；请先完成归档审批并入柜");
            }
        }
    }

    public List<ArchiveDestroyApproval> listByStatus(String approvalStatus) {
        LambdaQueryWrapper<ArchiveDestroyApproval> qw = new LambdaQueryWrapper<>();
        if (approvalStatus != null && !approvalStatus.isEmpty()) {
            qw.eq(ArchiveDestroyApproval::getApprovalStatus, approvalStatus);
        }
        qw.orderByDesc(ArchiveDestroyApproval::getCreateTime);
        List<ArchiveDestroyApproval> rows = archiveDestroyApprovalMapper.selectList(qw);
        fillDisplayNames(rows);
        return rows;
    }

    /** 销毁申请分页（原 listByStatus 保留兼容） */
    public PageResult<ArchiveDestroyApproval> pageByStatus(String approvalStatus, long pageNum, long pageSize) {
        return pageByStatus(approvalStatus, null, pageNum, pageSize);
    }

    /** 销毁申请分页 + 关键字检索：销毁单号 / 档案ID串 / 销毁事由。 */
    public PageResult<ArchiveDestroyApproval> pageByStatus(String approvalStatus, String keyword, long pageNum, long pageSize) {
        LambdaQueryWrapper<ArchiveDestroyApproval> qw = new LambdaQueryWrapper<>();
        if (approvalStatus != null && !approvalStatus.isEmpty()) {
            qw.eq(ArchiveDestroyApproval::getApprovalStatus, approvalStatus);
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            qw.and(w -> w.like(ArchiveDestroyApproval::getDestroyCode, kw)
                    .or().like(ArchiveDestroyApproval::getArchiveIds, kw)
                    .or().like(ArchiveDestroyApproval::getDestroyReason, kw));
        }
        qw.orderByDesc(ArchiveDestroyApproval::getCreateTime);
        Page<ArchiveDestroyApproval> p = archiveDestroyApprovalMapper.selectPage(Page.of(pageNum, pageSize), qw);
        fillDisplayNames(p.getRecords());
        return PageResult.of(p.getRecords(), p.getTotal(), pageNum, pageSize);
    }

    public ArchiveDestroyApproval getById(Long id) {
        ArchiveDestroyApproval approval = archiveDestroyApprovalMapper.selectById(id);
        if (approval == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁申请不存在: " + id);
        }
        fillDisplayNames(List.of(approval));
        return approval;
    }

    private void fillDisplayNames(List<ArchiveDestroyApproval> rows) {
        Set<Long> ids = new HashSet<>();
        for (ArchiveDestroyApproval row : rows) {
            if (row.getApplicantId() != null) ids.add(row.getApplicantId());
            if (row.getApproverId() != null) ids.add(row.getApproverId());
            if (row.getSecondApproverId() != null) ids.add(row.getSecondApproverId());
        }
        if (ids.isEmpty()) return;
        Map<Long, String> byId = new HashMap<>(sysAdminService.displayNames(ids));
        for (Long id : ids) {
            if (!byId.containsKey(id)) {
                String name = accounting.resolveUserName(TenantContext.getTenantId(), id);
                if (name != null) byId.put(id, name);
            }
        }
        for (ArchiveDestroyApproval row : rows) {
            String applicantName = row.getApplicantId() == null ? null : byId.get(row.getApplicantId());
            if (applicantName != null) {
                row.setApplicantUserName(applicantName);
                row.setApplicantName(applicantName);
            }
            row.setApproverName(row.getApproverId() == null ? null : byId.get(row.getApproverId()));
            row.setSecondApproverName(row.getSecondApproverId() == null
                    ? null : byId.get(row.getSecondApproverId()));
        }
    }

    private String nextDestroyCode() {
        try {
            return accountingNo.nextNumber(TenantContext.getTenantId(), "ARCHIVE_DESTROY");
        } catch (Exception e) {
            return "DESTROY-" + System.currentTimeMillis();
        }
    }
}