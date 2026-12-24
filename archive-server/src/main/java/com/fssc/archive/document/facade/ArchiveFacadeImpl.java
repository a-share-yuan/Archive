package com.fssc.archive.document.facade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.service.ArchiveDestroyService;
import com.fssc.archive.document.service.ArchiveIntegrityService;
import com.fssc.archive.document.service.ArchiveSearchIndexService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.facade.ArchiveFacade;
import com.fssc.archive.framework.facade.BillFacade;
import com.fssc.archive.framework.facade.dto.ArchiveInfoDTO;
import com.fssc.archive.framework.facade.dto.ArchiveRegisterDTO;
import com.fssc.archive.framework.paging.CountSnapshot;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 档案域 {@link ArchiveFacade} 实现：内部访问档案 Mapper，对外只暴露接口方法。
 *
 * <p>类级数据源路由为 {@code document}。跨域协作者使用各自的路由标注，
 * 档案表访问统一归入档案域数据源。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveFacadeImpl implements ArchiveFacade {

    private final OpArchiveMapper opArchiveMapper;
    /** 一卷多件后，"单据归哪卷"要并上卷内件清单这张表 */
    private final OpArchiveItemMapper archiveItemMapper;
    private final ArchiveDestroyApprovalMapper destroyApprovalMapper;
    private final ArchiveAccessLogMapper accessLogMapper;
    private final BillFacade billFacade;
    /** 归档完整性校验的出口：档案服务给出逐条未通过清单（归档链无人工复核节点） */
    private final ArchiveService archiveService;
    /** 完整性快照哈希的唯一算式；回单登记卷同样要封哈希，否则无从校验 */
    private final ArchiveIntegrityService archiveIntegrityService;
    /** 登记即入检索索引（目录要素），回单卷同样可被档案号／关联单号检索 */
    private final ArchiveSearchIndexService searchIndexService;
    private final AccountingSystemPort accountingAudit;
    /** 销毁唯一合规链入口（到期校验＋双人复核双签＋FM_DESTROY 起流程） */
    private final ArchiveDestroyService archiveDestroyService;
    /** V1.1.0 生命周期状态机：归档审批回调需同步推进阶段轴。 */
    private final com.fssc.archive.lifecycle.service.ArchiveLifecycleService lifecycleService;

    @Override
    public ArchiveInfoDTO findLatestByRefId(Long refId) {
        // ref_id 在本接口文档里＝「关联单据 ID」⇒ 只取单据语义类型的卷，防同号合同/回单卷冒充
        OpArchive archive = ArchiveDatabaseDialect.selectFirst(opArchiveMapper,
                new LambdaQueryWrapper<OpArchive>()
                        .eq(OpArchive::getRefId, refId)
                        .in(OpArchive::getArchiveType, ArchiveService.BILL_SCOPED_ARCHIVE_TYPES)
                        .orderByDesc(OpArchive::getId));
        if (archive == null) {
            return null;
        }
        // 返回前补充归档流程实例号，供工作台与联查视图使用。
        archiveService.enrichFlowKey(List.of(archive));
        return toDTO(archive);
    }

    @Override
    public List<ArchiveInfoDTO> findByBillId(Long billId) {
        if (billId == null) {
            return List.of();
        }
        // bill_id 与 ref_id 分开查询，各走对应索引，避免跨列 OR 触发全表扫描。
        List<OpArchive> rows = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        // bill_id 臂必须带类型过滤：合同/回单卷的 bill_id 与单据主键同号时会联查成别人的档案
        for (OpArchive a : opArchiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getBillId, billId)
                .in(OpArchive::getArchiveType, ArchiveService.BILL_SCOPED_ARCHIVE_TYPES))) {
            if (seen.add(a.getId())) {
                rows.add(a);
            }
        }
        for (OpArchive a : opArchiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getRefId, billId)
                .eq(OpArchive::getArchiveType, "BILL"))) {
            if (seen.add(a.getId())) {
                rows.add(a);
            }
        }
        rows.sort(Comparator.comparing(OpArchive::getId));
        // 一卷多件时，单据与案卷的完整关系以卷内件清单为准；合并卷表关联并去重。
        List<Long> volumeIds = new ArrayList<>();
        for (OpArchiveItem item : archiveItemMapper.selectList(
                new LambdaQueryWrapper<OpArchiveItem>()
                        .eq(OpArchiveItem::getBillId, billId)
                        .orderByAsc(OpArchiveItem::getId))) {
            if (item.getArchiveId() != null && !seen.contains(item.getArchiveId())) {
                volumeIds.add(item.getArchiveId());
                seen.add(item.getArchiveId());
            }
        }
        if (!volumeIds.isEmpty()) {
            List<OpArchive> extra = opArchiveMapper.selectBatchIds(volumeIds);
            extra.sort(Comparator.comparing(OpArchive::getId));
            rows = new ArrayList<>(rows);
            rows.addAll(extra);
        }
        archiveService.enrichFlowKey(rows);   // 补归档流号
        return rows.stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    public List<ArchiveInfoDTO> findByProcInstIds(Collection<String> procInstIds) {
        List<String> ids = procInstIds == null ? List.of() : procInstIds.stream()
                .filter(x -> x != null && !x.isBlank()).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return List.of();
        }
        List<OpArchive> rows = opArchiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .in(OpArchive::getProcInstId, ids)
                .orderByAsc(OpArchive::getId));
        // 这里查的是「单据流实例 → 档案」正向键（proc_inst_id 的 语义，不翻转）；
        // 顺带把每卷自己的归档流实例号也补充出来，正向/反向两个方向在同一次返回里都给全。
        archiveService.enrichFlowKey(rows);
        return rows.stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    public ArchiveInfoDTO findById(Long archiveId) {
        if (archiveId == null) {
            return null;
        }
        OpArchive archive = opArchiveMapper.selectById(archiveId);
        if (archive == null) {
            return null;
        }
        archiveService.enrichFlowKey(List.of(archive));   // 补归档流号
        return toDTO(archive);
    }

    @Override
    public Long registerBankSlipArchive(ArchiveRegisterDTO dto) {
        OpArchive ar = new OpArchive();
        ar.setTenantId(TenantContext.getTenantId());
        ar.setArchiveNo(dto.getArchiveNo());
        // 档案编码镜像编号；登记参数没有年度与期间时保持为空，不补造期间。
        ar.setArchiveCode(dto.getArchiveNo());
        // 登记簿的类型名称表只有一处权威（ArchiveService.ARCHIVE_TYPES），回单登记入口同样过校验
        ar.setArchiveType(archiveService.assertArchiveTypeDynamic(dto.getArchiveType()));
        ar.setRefId(dto.getRefId());
        // 来源公司直接写入；缺失时保持 null，由来源域补齐后再登记。
        ar.setCompanyId(dto.getCompanyId());
        // proc_inst_id 有意留空：银行回单挂的是流水/回单（refId），非单据审批链，无来源流程实例可回溯
        // bill_id 只在单据语义的类型集内才有意义 ⇒ 回单等非单据载体不再写它（来源仍由 ref_id+archive_type 承载）
        ar.setBillId(ArchiveService.isBillScopedType(dto.getArchiveType())
                ? dto.getBillId() : null);
        ar.setRefNo(dto.getRefNo());
        ar.setTitle(dto.getTitle());
        ar.setFileId(dto.getFileId());
        ar.setFilingUserId(dto.getFilingUserId());
        ar.setFilingTime(LocalDateTime.now());
        ar.setArchiveStatus(dto.getArchiveStatus());
        // 保管处置状态由归档状态统一派生。
        ar.setStatus(ArchiveService.dispositionOf(dto.getArchiveStatus()));
        ar.setIntegrityStatus(dto.getIntegrityStatus());
        ar.setRemark(dto.getRemark());
        opArchiveMapper.insert(ar);
        // 主键入库后按统一算式封存快照；哈希已计算不代表已校验，校验状态仍由闭环结论决定。
        String seal = archiveIntegrityService.snapshot(ar);
        OpArchive hashUpd = new OpArchive();
        hashUpd.setId(ar.getId());
        hashUpd.setIntegrityHash(seal);
        opArchiveMapper.updateById(hashUpd);
        ar.setIntegrityHash(seal);
        try {
            searchIndexService.indexArchive(ar);
        } catch (Exception ex) {
            log.warn("回单登记卷 {} 目录全文索引失败（不影响登记）: {}", ar.getId(), ex.getMessage());
        }
        return ar.getId();
    }

    @Override
    public List<String> preArchiveFailures(Long archiveId) {
        // 判据只有一处实现（完整性快照 + 内容物），本机审批与定稿分支共用，避免两套标准。
        return archiveService.preArchiveFailures(archiveId);
    }

    @Override
    public void handleArchiveApproval(Long archiveId, boolean approved) {
        OpArchive archive = opArchiveMapper.selectById(archiveId);
        if (archive == null) {
            log.warn("档案收尾: 不存在的档案 {}", archiveId);
            return;
        }
        if (!approved) {
            // 审批驳回时从 ARCHIVING 回退到 PENDING；执行阶段未写源单据归档标记，无需反向回写。
            OpArchive rollback = new OpArchive();
            rollback.setId(archiveId);
            rollback.setArchiveStatus("PENDING");
            opArchiveMapper.updateById(rollback);
            accountingAudit.recordAudit(TenantContext.getTenantId(), "FM_ARCHIVE", archiveId, archive.getArchiveNo(),
                    "op_archive", String.valueOf(archiveId), "UPDATE",
                    json(Collections.singletonMap("archiveStatus", archive.getArchiveStatus())),
                    json(Collections.singletonMap("archiveStatus", "PENDING")),
                    "归档审批驳回：在途态回退为待归档，可整改后重新执行归档");
            log.info("档案 {} 审批驳回 → archive_status {} → PENDING（待归档）",
                    archive.getArchiveNo(), archive.getArchiveStatus());
            // 生命周期同步回退到 SORTED；回退失败不影响归档状态回退。
            try {
                String stage = archive.getLifecycleStage();
                if (com.fssc.archive.lifecycle.service.ArchiveLifecycleService.ARCHIVING.equals(stage)
                        || com.fssc.archive.lifecycle.service.ArchiveLifecycleService.SHELVED.equals(stage)) {
                    lifecycleService.advance(archiveId,
                            com.fssc.archive.lifecycle.service.ArchiveLifecycleService.SORTED,
                            "FM_ARCHIVE 审批驳回");
                }
            } catch (Exception ex) {
                log.warn("档案 {} 生命周期回退 SORTED 失败（存量卷可忽略）: {}",
                        archiveId, ex.getMessage());
            }
            return;
        }
        // 定稿前必须过归档完整性校验。
        // 未通过＝不静默定稿，逐条写进记录（清单形态，非布尔）交人工处理；归档人/归档时间在立卷时已固化。
        List<String> failures = archiveService.preArchiveFailures(archiveId);
        if (!failures.isEmpty()) {
            OpArchive flagged = new OpArchive();
            flagged.setId(archiveId);
            flagged.setIntegrityStatus("MISMATCH");
            opArchiveMapper.updateById(flagged);
            Map<String, Object> statusOnly = new LinkedHashMap<>();
            statusOnly.put("status", archive.getStatus());
            accountingAudit.recordAudit(TenantContext.getTenantId(), "FM_ARCHIVE", archiveId, archive.getArchiveNo(),
                    "op_archive", String.valueOf(archiveId), "UPDATE",
                    json(statusOnly), json(statusOnly),
                    "归档完整性检查未通过，未自动定稿：" + String.join("；", failures));
            log.warn("档案 {} 归档完整性检查未通过（{} 项），保持 {} 不定稿：{}",
                    archive.getArchiveNo(), failures.size(), archive.getStatus(), failures);
            return;
        }
        // 归档人：审批收尾通常有登录上下文，取不到时保持 NULL，不造假人。
        // 同一 operator 既用于档案侧「上架登记字段」补写，也用于单据侧 archive_by，两端规则一致。
        Long operator = null;
        LoginUser u = UserContext.get();
        if (u != null) {
            operator = u.getUserId();
        }
        LocalDateTime finalizedAt = LocalDateTime.now();
        archiveIntegrityService.applyTimestamp(archive);
        // 最终状态三件套（archive_status=ARCHIVED + archived_at + integrity_status=VERIFIED）
        // 只在审批闭环这一处写：执行归档只进 ARCHIVING，定稿落在这里。
        // 完整性校验刚通过（哈希重算与归档快照一致）才置 VERIFIED——"已算哈希"不等于"已校验"。
        // 两列不能都写 'ARCHIVED'：'ARCHIVED' 不在 status 的名称表里
        // （FILED/EXPIRED/DESTROYED）。archive_status＝真相源，落 ARCHIVED，
        // status＝同源镜像按 ArchiveService.dispositionOf 派生（落 FILED＝案卷已登记在架）。
        OpArchive upd = new OpArchive();
        upd.setId(archiveId);
        upd.setArchiveStatus("ARCHIVED");
        upd.setStatus(ArchiveService.dispositionOf("ARCHIVED"));
        upd.setArchivedAt(finalizedAt);
        upd.setIntegrityStatus("VERIFIED");
        // filing_user_id/filing_time 在立卷时已由 ArchiveService.createArchive 写入，本处补的是收尾兜底——
        // 早期立的历史卷、以及无登录上下文的立卷行两列可能为空，不让归档结论无人可追。
        // 仅在 NULL 时补写，已有立卷人／立卷时间一律不覆盖（立卷动作与定稿动作各自记录，不混为一谈）。
        if (archive.getFilingUserId() == null) {
            upd.setFilingUserId(operator);
        }
        if (archive.getFilingTime() == null) {
            upd.setFilingTime(finalizedAt);
        }
        opArchiveMapper.updateById(upd);
        log.info("档案 {} 归档审批通过: → ARCHIVED（定稿人={}）", archive.getArchiveNo(), operator);

        // V1.1.0 生命周期轴同步：
        // 电子卷无实物入柜动作 → 审批通过即推进 SHELVED（逻辑上架）；
        // 纸质卷必须等装箱入柜动作（ArchiveBoxingService.shelve）才推进，
        // 否则生命周期会先于实物到位，"凭证穿透拿货架号"会拿到空值。
        try {
            String stage = archive.getLifecycleStage();
            if (com.fssc.archive.lifecycle.service.ArchiveLifecycleService.ARCHIVING.equals(stage)
                    && "ELECTRONIC".equals(archive.getCarrierType())) {
                lifecycleService.advance(archiveId,
                        com.fssc.archive.lifecycle.service.ArchiveLifecycleService.SHELVED,
                        "FM_ARCHIVE 审批通过（电子卷免实物入柜）");
            }
        } catch (Exception ex) {
            log.warn("档案 {} 电子卷生命周期推进 SHELVED 失败: {}", archiveId, ex.getMessage());
        }
        // 状态机闭环：归档审批通过同步回写源单据归档状态（去重）。
        // exp_bill 用 status(业务态:PAID/...) + archiveStatus(归档态:ARCHIVED) 双字段表达状态机 ARCHIVED 段。
        // 白名单只放行 BILL 时，凭证归档（EXPENSE）审批通过什么都不回写，单据侧要等次日 02:00
        // 定时任务代写，且代写不留归档人；故白名单按 ref_id 语义取 ArchiveService.BILL_SCOPED_ARCHIVE_TYPES
        // ＝{BILL, EXPENSE, PAYMENT}（付款/结算单本身就在 exp_bill）。VOUCHER/CONTRACT/INVOICE/REPORT/OTHER
        // 与 BANK_SLIP 的 ref_id 属别的域主键，跨域裸主键回写必串号，不放行。
        // 谓词收拢到 ArchiveService 一处，两条链路共用同一把尺，避免分叉。
        // 一卷可多件 ⇒ 定稿回写按<b>卷内件清单</b>逐件执行（历史卷无件行时回落首件镜像），
        // 否则"卷归档了、卷里其余单据仍显示未归档"，溯源第 6 格会永久灰在那。
        List<Long> billIds = new ArrayList<>();
        for (OpArchiveItem i : archiveService.listVolumeItems(archiveId)) {
            if (i.getBillId() != null) {
                billIds.add(i.getBillId());
            }
        }
        if (billIds.isEmpty()) {
            Long legacy = ArchiveService.resolveSourceBillId(archive);
            if (legacy != null) {
                billIds.add(legacy);
            }
        }
        int written = 0;
        for (Long billId : billIds) {
            if (billFacade.findBillForArchive(billId) == null) {
                continue;   // 非费用单据（他域载体）不在此回写，跨域裸主键不得借用
            }
            try {
                billFacade.markArchived(billId, operator, finalizedAt);
                written++;
            } catch (Exception ex) {
                log.error("档案 {} 回写源单据 {} 归档状态失败: {}", archive.getArchiveNo(), billId, ex.getMessage(), ex);
            }
        }
        if (written > 0) {
            log.info("档案 {} 定稿回写 {} 张源单据归档状态 ARCHIVED（归档人={}）",
                    archive.getArchiveNo(), written, operator);
        } else if (ArchiveService.isBillScopedType(archive.getArchiveType())) {
            log.warn("档案 {} 未回写源单据：卷内件与 bill_id/ref_id 均未指向费用单据（类型 {}）",
                    archive.getArchiveNo(), archive.getArchiveType());
        }
    }

    @Override
    public void handleDestroyApproval(Long approvalId, boolean approved) {
        ArchiveDestroyApproval approval = destroyApprovalMapper.selectById(approvalId);
        if (approval == null) {
            log.warn("档案销毁收尾: 不存在的销毁审批单 {}", approvalId);
            return;
        }
        ArchiveDestroyApproval upd = new ArchiveDestroyApproval();
        upd.setId(approvalId);
        if (!approved) {
            upd.setApprovalStatus("REJECTED");
            destroyApprovalMapper.updateById(upd);
            // 驳回后把卷从「销毁鉴定中」退回在架（DISPOSING → SHELVED），与双签驳回同一收尾。
            archiveDestroyService.releaseDisposingAfterReject(approvalId);
            log.info("档案销毁 {} 审批驳回 → REJECTED", approval.getDestroyCode());
            return;
        }
        // 流程终审不替代双人复核，也不提前写销毁结论；否则执行前的到期复验会把档案误判为已销毁。
        if (approval.getSecondApproverId() != null) {
            upd.setApprovalStatus("APPROVED");
            upd.setApprovedAt(LocalDateTime.now());
            destroyApprovalMapper.updateById(upd);
        }
        log.info("档案销毁 {} 流程终审完成，等待双签与监销回执", approval.getDestroyCode());
    }

    @Override
    public void handleBorrowApproval(Long accessLogId, boolean approved) {
        handleBorrowApproval(accessLogId, approved, null);
    }

    /** 审批收尾补写 approver_id＝终审操作人（引擎线程无登录态，只认事件带回的值，null 不猜）。 */
    @Override
    public void handleBorrowApproval(Long accessLogId, boolean approved, Long endOperUserId) {
        ArchiveAccessLog log0 = accessLogMapper.selectById(accessLogId);
        if (log0 == null) {
            log.warn("档案借阅收尾: 不存在的借阅单 {}", accessLogId);
            return;
        }
        ArchiveAccessLog upd = new ArchiveAccessLog();
        upd.setId(accessLogId);
        upd.setApprovalStatus(approved ? "APPROVED" : "REJECTED");
        if (approved) {
            upd.setApprovedAt(LocalDateTime.now());
            if (endOperUserId != null) {
                upd.setApproverId(endOperUserId);
            }
        }
        accessLogMapper.updateById(upd);
        log.info("档案借阅单 {} 审批收尾 → {}（审批人 {}）", accessLogId, upd.getApprovalStatus(), upd.getApproverId());
    }

    // 域外读取（报表／联查／合规导出）

    @Override
    public List<OpArchive> findAllForExport() {
        return opArchiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .orderByAsc(OpArchive::getId));
    }

    @Override
    public List<OpArchive> findByBillIdOrVoucherIds(Long billId, Collection<Long> voucherIds) {
        LambdaQueryWrapper<OpArchive> qw = new LambdaQueryWrapper<>();
        if (voucherIds == null || voucherIds.isEmpty()) {
            qw.eq(OpArchive::getBillId, billId);
        } else {
            qw.and(w -> w.eq(OpArchive::getBillId, billId)
                    .or().in(OpArchive::getVoucherId, voucherIds));
        }
        qw.orderByDesc(OpArchive::getCreateTime);
        return opArchiveMapper.selectList(qw);
    }

    // 域外写入（共享作业页的档案箱）

    @Override
    public PageResult<OpArchive> pageArchives(long pageNum, long pageSize, String archiveType, String status) {
        LambdaQueryWrapper<OpArchive> qw = buildArchiveFilter(archiveType, status);
        qw.orderByDesc(OpArchive::getId);
        // searchCount=false + 60 秒快照：档案表（op_archive 65 万行/份，8 份后 580 万行）
        // 的 COUNT 是无索引可救的 O(N)，而翻页时每页都要重算一次，纯浪费。
        Page<OpArchive> page = Page.of(pageNum, pageSize);
        page.setSearchCount(false);
        Page<OpArchive> p = opArchiveMapper.selectPage(page, qw);
        long total = CountSnapshot.of(
                "op_archive|" + TenantContext.getTenantId() + "|" + CountSnapshot.scopeFingerprint()
                        + "|" + (archiveType == null ? "-" : archiveType.trim())
                        + "|" + (status == null ? "-" : status.trim()),
                () -> opArchiveMapper.selectCount(buildArchiveFilter(archiveType, status)));
        archiveService.enrichFlowKey(p.getRecords());   // 补归档流号（列表端点统一挂）
        return PageResult.of(p.getRecords(), total, pageNum, pageSize);
    }

    /**
     * 档案列表筛选条件（取数与计数共用，避免「共 N 条」与列表口径漂移）。
     *
     * <p>入参名沿用前端的 status，但判定列改按真相源 {@code archive_status}
     * （见 {@link #toArchiveStatusAxis}）。</p>
     */
    private LambdaQueryWrapper<OpArchive> buildArchiveFilter(String archiveType, String status) {
        LambdaQueryWrapper<OpArchive> qw = new LambdaQueryWrapper<>();
        if (archiveType != null && !archiveType.isBlank()) {
            qw.eq(OpArchive::getArchiveType, archiveType);
        }
        if (status != null && !status.isBlank()) {
            // 入参名沿用前端的 status，但判定列改按真相源 archive_status——
            // 传 ARCHIVED/PENDING/ARCHIVING/DISPOSED 按归档流程轴筛；兼容老调用方传保管轴取值（FILED/DESTROYED）。
            qw.eq(OpArchive::getArchiveStatus, toArchiveStatusAxis(status));
        }
        return qw;
    }

    /** 保管轴取值 → 归档流程轴取值的兼容折算（FILED→ARCHIVED、DESTROYED→DISPOSED，其余原样） */
    private static String toArchiveStatusAxis(String status) {
        String s = status.trim().toUpperCase();
        return switch (s) {
            case "FILED" -> "ARCHIVED";
            case "DESTROYED" -> "DISPOSED";
            default -> s;
        };
    }

    @Override
    public Long createArchive(OpArchive a) {
        if (a.getArchiveNo() == null || a.getArchiveNo().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案编号必填");
        }
        // 查重：已销毁(DESTROYED)的档案释放档案号（物理清理），其余报重
        List<OpArchive> exist = opArchiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveNo, a.getArchiveNo()));
        for (OpArchive e : exist) {
            if (!"DESTROYED".equals(e.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案编号已存在: " + a.getArchiveNo());
            }
            opArchiveMapper.hardDelete(e.getId());
        }
        a.setId(null);
        if (a.getStatus() == null) {
            // status 是 archive_status 的冗余镜像，取值走档案域同一把尺（ArchiveService.dispositionOf）
            String mirrored = ArchiveService.dispositionOf(a.getArchiveStatus());
            a.setStatus(mirrored != null ? mirrored : "FILED");
        }
        if (a.getFilingTime() == null) {
            a.setFilingTime(LocalDateTime.now());
        }
        opArchiveMapper.insert(a);
        return a.getId();
    }

    @Override
    public void updateArchive(OpArchive a) {
        if (a == null || a.getId() == null || opArchiveMapper.selectById(a.getId()) == null) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "档案不存在: " + (a == null ? null : a.getId()));
        }
        opArchiveMapper.updateById(a);
    }

    @Override
    public Long requestDestroy(List<Long> archiveIds, String reason, Long operatorId) {
        return archiveDestroyService.createDestroyRequest(archiveIds, reason, operatorId);
    }

    /** 解析 JSON 数组字符串形式的档案 ID 列表（容错纯 CSV） */
    private List<Long> parseIds(String archiveIds) {
        if (archiveIds == null || archiveIds.isBlank()) {
            return List.of();
        }
        String cleaned = archiveIds.replace("[", "").replace("]", "").replace("\"", "").trim();
        if (cleaned.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(cleaned.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .map(Long::valueOf).collect(Collectors.toList());
    }

    private ArchiveInfoDTO toDTO(OpArchive a) {
        ArchiveInfoDTO dto = new ArchiveInfoDTO();
        dto.setId(a.getId());
        dto.setArchiveNo(a.getArchiveNo());
        dto.setArchiveCode(a.getArchiveCode());
        dto.setArchiveType(a.getArchiveType());
        dto.setArchiveYear(a.getArchiveYear());
        dto.setArchivePeriod(a.getArchivePeriod());
        dto.setRefId(a.getRefId());
        dto.setBillId(a.getBillId());
        dto.setProcInstId(a.getProcInstId());
        // 两个方向的实例号都给（源单据流＝procInstId，本卷归档流＝archiveProcInstId／archiveFlowStatus）
        dto.setArchiveProcInstId(a.getArchiveProcInstId());
        dto.setArchiveFlowStatus(a.getArchiveFlowStatus());
        dto.setVoucherId(a.getVoucherId());
        dto.setRelatedIds(a.getRelatedIds());
        dto.setRefNo(a.getRefNo());
        dto.setTitle(a.getTitle());
        dto.setCompanyId(a.getCompanyId());
        dto.setPeriodYear(a.getPeriodYear());
        dto.setPeriodMonth(a.getPeriodMonth());
        dto.setFileId(a.getFileId());
        dto.setFilingUserId(a.getFilingUserId());
        dto.setFilingTime(a.getFilingTime());
        dto.setRetentionYears(a.getRetentionYears());
        dto.setDestroyDate(a.getDestroyDate());
        dto.setIntegrityHash(a.getIntegrityHash());
        dto.setIntegrityStatus(a.getIntegrityStatus());
        dto.setArchiveStatus(a.getArchiveStatus());
        dto.setArchivedAt(a.getArchivedAt());
        dto.setDestroyedAt(a.getDestroyedAt());
        dto.setStatus(a.getStatus());
        dto.setRemark(a.getRemark());
        dto.setCreateTime(a.getCreateTime());
        dto.setUpdateTime(a.getUpdateTime());
        return dto;
    }

    /** 审计快照序列化（失败降级为 null，不阻断归档动作）。 */
    private static String json(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(o);
        } catch (Exception ex) {
            return null;
        }
    }
}
