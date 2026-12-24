package com.fssc.archive.lifecycle.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveLocalFileService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.document.event.AutoArchiveEvent;
import com.fssc.archive.document.service.AutoArchiveService;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 统一收集服务：将六类来源与外部推送归一到同一条提交、转换、转卷和退回流水线。
 *
 * <p>来源差异仅在取数方式，收集后的校验、政策判定、转卷与退回共用 {@link #convertToArchive()}。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveIntakeService {

    /** 来源类型到档案类型的映射；AP 发票单独归为 INVOICE。 */
    private static final Map<String, String> SOURCE_ARCHIVE_TYPE = Map.of(
            "FM1_1", "BILL",      // 报账单
            "FM1_2", "INVOICE",   // AP发票（含发货单）
            "FM1_3", "VOUCHER",   // 手工凭证
            "FM1_4", "OTHER",     // 非凭证单据
            "FM1_5", "CONTRACT",  // 合同
            "FM1_6", "PAYMENT",   // AP付款单
            "INBOUND", "BILL"     // 外部推送默认，可按 bizType 覆盖
    );

    private final ArSubmissionMapper submissionMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper itemMapper;
    private final ArchiveService archiveService;
    private final ArchiveLocalFileService localFileService;
    private final AccountingSystemPort accounting;
    private final ArchivePolicyService policyService;
    private final ArchiveLifecycleService lifecycleService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 从会计系统拉取待归档单据，登记为统一提交单。
     *
     * @param sourceType  来源类型
     * @param companyId   公司ID（可空）
     * @param archiveYear 档案年度
     * @return 新建/命中提交单 ID 列表
     */
    @Transactional(rollbackFor = Exception.class)
    public List<Long> pullPending(String sourceType, Long companyId, Integer archiveYear) {
        if (!SOURCE_ARCHIVE_TYPE.containsKey(sourceType)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "不支持的来源类型：" + sourceType);
        }
        List<AccountingSystemPort.PendingBill> pending =
                accounting.listPendingArchiveBills(currentTenant(), companyId, 500);
        if (pending == null || pending.isEmpty()) return List.of();

        java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
        for (AccountingSystemPort.PendingBill b : pending) {
            String extKey = String.valueOf(b.billId());
            ArSubmission exist = ArchiveDatabaseDialect.selectFirst(submissionMapper,
                    Wrappers.<ArSubmission>lambdaQuery()
                            .eq(ArSubmission::getSourceType, sourceType)
                            .eq(ArSubmission::getExternalKey, extKey));
            if (exist != null) { ids.add(exist.getId()); continue; }

            ArSubmission s = new ArSubmission();
            s.setSubmissionNo(nextNo());
            s.setSourceType(sourceType);
            s.setExternalKey(extKey);
            s.setBizType(SOURCE_ARCHIVE_TYPE.get(sourceType));
            s.setBizId(b.billId());
            s.setBizNo(b.billNo());
            s.setTitle(b.title());
            // PendingBill.period 形如 "2026-11" / "2026"，取前4位作年度
            Integer year = archiveYear;
            if (year == null && b.period() != null && b.period().length() >= 4) {
                try { year = Integer.valueOf(b.period().substring(0, 4)); }
                catch (NumberFormatException ignored) { year = LocalDateTime.now().getYear(); }
            }
            s.setArchiveYear(year == null ? LocalDateTime.now().getYear() : year);
            s.setCarrierType("ELECTRONIC");
            s.setSubmitterId(currentUserId());
            s.setSubmittedAt(LocalDateTime.now());
            s.setStatus("RECEIVED");
            submissionMapper.insert(s);

            ArchivePolicyService.PolicyDecision d = policyService.decide(
                    s.getArchiveYear(), s.getCarrierType(), true, true, true, true, true,
                    s.getId(), null);
            s.setPolicyMode(d.mode);
            s.setPolicyCheckedAt(LocalDateTime.now());
            s.setRetentionYears(d.retentionYears);
            submissionMapper.updateById(s);
            ids.add(s.getId());
        }
        log.info("[收集] 来源={} 拉取待归档单据 {} 条", sourceType, ids.size());
        return ids;
    }

    /** 提交单审核通过，事务提交后自动归集附件并执行四性预检。 */
    @Transactional(rollbackFor = Exception.class)
    public Long approve(Long submissionId) {
        ArSubmission submission = submissionMapper.selectById(submissionId);
        if (submission == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        }
        if ("CONVERTED".equals(submission.getStatus())) {
            return submission.getArchiveId();
        }
        if (!"RECEIVED".equals(submission.getStatus()) && !"CHECKED".equals(submission.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已退回或驳回的提交单不得审核通过");
        }
        submission.setStatus("CHECKED");
        submissionMapper.updateById(submission);
        eventPublisher.publishEvent(new AutoArchiveEvent(currentTenant(), AutoArchiveService.SUBMISSION, submissionId));
        return submissionId;
    }

    /**
     * 提交单 → 正式档案卷（六源共用）。
     *
     * <p>复用现有 {@code ArchiveService.createArchive()} 建档，不另起一套建档逻辑；
     * 转换后供 {@code SORTED} 阶段守卫识别（status=CONVERTED + policyCheckedAt 非空）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long convertToArchive(Long submissionId) {
        ArSubmission s = submissionMapper.selectById(submissionId);
        if (s == null) throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        if ("CONVERTED".equals(s.getStatus())) return s.getArchiveId(); // 幂等
        if ("RETURNED".equals(s.getStatus()) || "REJECTED".equals(s.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已退回/驳回的提交单不得转换");
        }
        if (!"CHECKED".equals(s.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单须审核通过后才能自动归档");
        }
        if (s.getPolicyCheckedAt() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单未做79号令政策判定");
        }

        String archiveType = SOURCE_ARCHIVE_TYPE.getOrDefault(
                s.getSourceType(), s.getBizType() == null ? "BILL" : s.getBizType());
        try {
            archiveType = archiveService.assertArchiveTypeDynamic(archiveType);
        } catch (Exception ex) {
            log.warn("[收集] 提交单 {} 档案类型 {} 不在词表，回落 BILL", s.getId(), archiveType);
            archiveType = "BILL";
        }
        if (s.getArchiveYear() == null) {
            s.setArchiveYear(LocalDateTime.now().getYear());
        }
        Long sourceId = s.getBizId() == null ? s.getId() : s.getBizId();
        String archivePeriod = String.format("%04d-12", s.getArchiveYear());
        Long archiveId = archiveService.createArchive(
                sourceId, archiveType, s.getArchiveYear(), archivePeriod,
                s.getRetentionYears(), s.getCarrierType());

        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive.getTitle() == null || archive.getTitle().isBlank()) {
            archive.setTitle(s.getTitle() == null || s.getTitle().isBlank() ? s.getBizNo() : s.getTitle());
        }
        if (archive.getRefNo() == null || archive.getRefNo().isBlank()) {
            archive.setRefNo(s.getBizNo());
        }
        archiveMapper.updateById(archive);

        List<OpArchiveItem> items = archiveService.listVolumeItems(archiveId);
        OpArchiveItem item = items.isEmpty() ? null : items.get(0);
        if (item == null) {
            item = new OpArchiveItem();
            item.setArchiveId(archiveId);
            item.setSeqNo(1);
            item.setArchiveNo(archiveService.itemArchiveNo(archive, 1));
            item.setBillType(s.getSourceType());
            item.setBillId(sourceId);
            item.setBillNo(s.getBizNo());
            item.setTitle(archive.getTitle());
            item.setCompanyId(archive.getCompanyId());
            item.setCreateTime(LocalDateTime.now());
            item.setUpdateTime(LocalDateTime.now());
            itemMapper.insert(item);
        }
        localFileService.importSubmissionFiles(archiveId, item.getId(), submissionId);

        s.setArchiveId(archiveId);
        s.setStatus("CONVERTED");
        s.setLifecycleStage(ArchiveLifecycleService.SUBMITTED);
        submissionMapper.updateById(s);

        log.info("[收集] 提交单 {} → 档案卷 {}（来源={} 政策={}）",
                s.getSubmissionNo(), archiveId, s.getSourceType(), s.getPolicyMode());
        return archiveId;
    }

    /**
     * FM3-1 报账单退回：提交单回退到提交人，记录原因与时间。
     */
    @Transactional(rollbackFor = Exception.class)
    public void returnToSubmitter(Long submissionId, String reason) {
        ArSubmission s = submissionMapper.selectById(submissionId);
        if (s == null) throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "退回必须填写原因");
        }
        if (s.getArchiveId() != null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已转成档案卷的提交单不得直接退回，请走归档审批驳回");
        }
        s.setStatus("RETURNED");
        s.setReturnReason(reason);
        s.setReturnedAt(LocalDateTime.now());
        s.setReturnedBy(currentUserId());
        submissionMapper.updateById(s);

        // 同步通知会计系统侧提交人（失败只记 warn，不阻断退回）
        if (s.getBizId() != null) {
            try {
                accounting.notify(currentTenant(),
                        s.getSubmitterId() == null ? List.of() : List.of(s.getSubmitterId()),
                        "档案提交退回", "单据 " + s.getBizNo() + " 被退回：" + reason);
            } catch (Exception ex) {
                log.warn("[FM3-1] 退回通知失败 submission={}", submissionId, ex);
            }
        }
        log.info("[FM3-1] 提交单 {} 退回：{}", s.getSubmissionNo(), reason);
    }

    /** 列出提交单。 */
    public List<ArSubmission> list(String sourceType, String status) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ArSubmission> qw =
                Wrappers.<ArSubmission>lambdaQuery();
        if (sourceType != null && !sourceType.isBlank()) qw.eq(ArSubmission::getSourceType, sourceType);
        if (status != null && !status.isBlank()) qw.eq(ArSubmission::getStatus, status);
        List<ArSubmission> rows = submissionMapper.selectList(qw.orderByDesc(ArSubmission::getId));
        fillArchiveDisplayFields(rows);
        return rows;
    }

    private void fillArchiveDisplayFields(List<ArSubmission> rows) {
        Set<Long> archiveIds = rows.stream().map(ArSubmission::getArchiveId)
                .filter(id -> id != null).collect(Collectors.toSet());
        if (archiveIds.isEmpty()) return;
        Map<Long, OpArchive> archives = archiveMapper.selectBatchIds(archiveIds).stream()
                .collect(Collectors.toMap(OpArchive::getId, archive -> archive));
        for (ArSubmission row : rows) {
            OpArchive archive = row.getArchiveId() == null ? null : archives.get(row.getArchiveId());
            if (archive == null) continue;
            row.setArchiveNo(archive.getArchiveNo());
            row.setArchiveTitle(archive.getTitle());
        }
    }

    /** 提交单详情（含文件清单解析）。 */
    public Map<String, Object> detail(Long submissionId) {
        ArSubmission s = submissionMapper.selectById(submissionId);
        if (s == null) throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        List<Object> files = List.of();
        if (s.getFileManifest() != null && !s.getFileManifest().isBlank()) {
            try {
                files = objectMapper.readValue(s.getFileManifest(),
                        new TypeReference<List<Object>>() { });
            } catch (Exception ignored) { /* 坏 JSON 不影响主流程 */ }
        }
        fillArchiveDisplayFields(List.of(s));
        Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("id", s.getId());
        r.put("submissionNo", s.getSubmissionNo());
        r.put("sourceType", s.getSourceType());
        r.put("bizNo", s.getBizNo() == null ? "" : s.getBizNo());
        r.put("title", s.getTitle() == null ? "" : s.getTitle());
        r.put("status", s.getStatus());
        r.put("policyMode", s.getPolicyMode() == null ? "" : s.getPolicyMode());
        r.put("archiveId", s.getArchiveId() == null ? 0 : s.getArchiveId());
        r.put("archiveNo", s.getArchiveNo() == null ? "" : s.getArchiveNo());
        r.put("archiveTitle", s.getArchiveTitle() == null ? "" : s.getArchiveTitle());
        r.put("archiveYear", s.getArchiveYear() == null ? 0 : s.getArchiveYear());
        r.put("returnReason", s.getReturnReason() == null ? "" : s.getReturnReason());
        r.put("files", files);
        return r;
    }

    private String nextNo() {
        String yyyy = String.valueOf(LocalDateTime.now().getYear());
        Long c = submissionMapper.selectCount(Wrappers.<ArSubmission>lambdaQuery()
                .likeRight(ArSubmission::getSubmissionNo, "SUB" + yyyy));
        return String.format("SUB%s%05d", yyyy, (c == null ? 0 : c) + 1);
    }

    private Long currentTenant() {
        return com.fssc.archive.framework.tenant.TenantContext.getTenantId();
    }

    private Long currentUserId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }
}
