package com.fssc.archive.document.service;


import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.facade.BillFacade;
import com.fssc.archive.framework.facade.ImageFacade;
import com.fssc.archive.framework.facade.dto.BillArchiveDTO;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.job.ArchiveJobHeartbeat;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;


import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.VoucherBrief;
import com.fssc.archive.framework.datasource.FsscDataSource;
import java.util.Collections;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 档案归档（关联：档案调阅/归档）。
 * 闭环：审批完成 + 影像完整的单据进入待归档清单 → 归档执行（关联文件迁移至 archive 存储区
 * + 生成待归档案卷 + 等待 FM_ARCHIVE 审批）→ 审批通过后标记单据已归档，档案可查可看影像。
 *
 * <p>跨域访问通过 {@code ImageFacade} 查询与迁移影像，通过 {@code BillFacade} 查询和标记单据，
 * 不直接依赖影像域与单据域 Mapper。</p>
 */
@Slf4j
@Service("billArchiveService")
@RequiredArgsConstructor
@FsscDataSource("document")
public class BillArchiveService {

    private final OpArchiveMapper archiveMapper;
    private final ArchiveJobHeartbeat jobHeartbeatService;
    private final BillFacade billFacade;
    private final ImageFacade imageFacade;
    /** 审计扩面：单据状态跃迁记录 */
    private final AccountingSystemPort accountingAudit;
    /** 按凭证号查询凭证 ID。 */
    private final AccountingSystemPort accountingVoucher;
    /** 完整性哈希的唯一算式，写入前必须使用。 */
    private final ArchiveIntegrityService archiveIntegrityService;
    /**
     * 重复立卷判重复用 {@code ArchiveService.findLiveVolumes}，
     * 保持影像归档与电子立卷的判重规则一致。
     */
    private final ArchiveService archiveService;
    /**
     * 非集中管理公司（{@code archive_mode=NON_CENTRAL}）无实物流，不适用实物签收前置校验；
     * 模式判定复用 {@code DeliveryService.isNonCentralArchive}。
     */
    private final AccountingSystemPort accountingMode;

    /**
     * 定时归档的兜底租户：档案库还没有任何卷时，无法从 op_archive 枚举租户。
     * 单租户部署默认 1；多租户部署可注入 ARCHIVE_JOBS_DEFAULT_TENANT_ID 覆盖。
     */
    @Value("${archive.jobs.default-tenant-id:1}")
    private Long defaultTenantId;

    /**
     * 电子凭证治理闸：疑似重复票 / 票面与入账不一致未处置的单据不得立卷。
     * 与 {@code ArchiveService.archive} 共用同一实现，避免「自动腿松、人工腿紧」。
     */
    private final com.fssc.archive.inbound.service.VoucherGovernanceService voucherGovernance;

    /** 待归档单据：审批完成且影像完整；archiveStatus 空＝未归档，ARCHIVED＝已归档，ALL＝不限。 */
    public PageResult<BillArchiveDTO> pendingBills(long pageNum, long pageSize, String billType, String keyword,
                                                   String archiveStatus) {
        return billFacade.findPendingArchiveBills(pageNum, pageSize, billType, keyword, archiveStatus);
    }

    /** 归档执行：迁移文件到 archive 区 + 建档案记录 + 标记单据，返回归档单据数 */
    @Transactional(rollbackFor = Exception.class)
    public int doArchive(List<Long> billIds) {
        if (billIds == null || billIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "未选择待归档单据");
        }
        Long userId = null;
        try {
            LoginUser u = UserContext.get();
            userId = u == null ? null : u.getUserId();
        } catch (Exception ignored) { /* 定时任务无用户上下文 */ }
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        // 按来源单据键检查现有/在途卷；命中即跳过，批次内其他单据继续处理并汇总原卷号。
        List<String> alreadyFiled = new ArrayList<>();
        // 归档前置校验——实物未签收（delivery_status=UNSIGNED）不得归档，防「签收沦为事后补章」；
        // 不整批报错，批次内其余单据照做，末尾如实提示（历史倒挂行只读清单交人工，NULL=历史未纳管放行）
        List<String> unsignedBills = new ArrayList<>();
        // 电子凭证治理未通过（疑似重复票 / 票面与入账不一致）同样逐单跳过并汇总
        List<String> voucherBlockedBills = new ArrayList<>();
        for (Long billId : billIds) {
            BillArchiveDTO bill = billFacade.findBillForArchive(billId);
            if (bill == null) {
                continue;
            }
            if ("ARCHIVED".equals(bill.getArchiveStatus())) {
                continue; // 去重：已归档跳过
            }
            // 非集中管理公司无实物流，UNSIGNED 不构成阻断（集中公司行为不变）
            if ("UNSIGNED".equals(bill.getDeliveryStatus())
                    && !accountingMode.isNonCentralArchive(TenantContext.getTenantId(), bill.getCompanyId())) {
                unsignedBills.add(bill.getBillNo() == null ? ("单据#" + billId) : bill.getBillNo());
                log.warn("归档跳过：单据 {} 实物未签收（delivery_status=UNSIGNED），归档前置未满足", bill.getBillNo());
                continue;
            }
            // 入口闸：电子凭证治理——疑似重复票 / 票面与入账不一致未处置，逐单跳过并汇总原因。
            // 只按凭证号判定：ar_standard_voucher/ar_einvoice 的归属键就是 voucher_no，
            // 不在这里再查一次会计系统（归档批次可能几百单，逐单远程调用会把归档拖死）。
            List<String> gateIssues = voucherGovernance.findGateIssues(
                    java.util.Collections.emptySet(),
                    bill.getVoucherNo() == null ? java.util.Collections.emptySet()
                            : java.util.Set.of(bill.getVoucherNo()));
            if (!gateIssues.isEmpty()) {
                String label = bill.getBillNo() == null ? ("单据#" + billId) : bill.getBillNo();
                voucherBlockedBills.add(label + "（" + String.join("；", gateIssues) + "）");
                log.warn("归档跳过：单据 {} 电子凭证治理未通过：{}", bill.getBillNo(), gateIssues);
                continue;
            }
            List<OpArchive> liveVolumes = archiveService.findLiveVolumes(billId, "BILL");
            if (!liveVolumes.isEmpty()) {
                StringBuilder nos = new StringBuilder(bill.getBillNo() == null ? ("单据#" + billId) : bill.getBillNo()).append("→");
                for (int i = 0; i < liveVolumes.size(); i++) {
                    OpArchive v = liveVolumes.get(i);
                    if (i > 0) {
                        nos.append('/');
                    }
                    nos.append(v.getArchiveNo() == null ? ("档案#" + v.getId()) : v.getArchiveNo());
                }
                alreadyFiled.add(nos.toString());
                log.warn("归档跳过：单据 {} 已存在在册/在途档案卷 {} 张，不重复立卷", bill.getBillNo(), liveVolumes.size());
                continue;
            }
            // 1. 通过 Facade 收集单据附件与影像文件 ID。
            Set<Long> fileIds = new LinkedHashSet<>();
            billFacade.getAttachFileIdsByBillId(billId).forEach(fileIds::add);
            imageFacade.getFileIdsByBillId(billId).forEach(fileIds::add);
            // 2. 通过 ImageFacade 将文件迁移到归档区。
            List<SysFile> moved = new ArrayList<>();
            for (Long fileId : fileIds) {
                try {
                    SysFile m = imageFacade.moveFileToArchive(fileId);
                    if (m != null) {
                        moved.add(m);
                    }
                } catch (Exception e) {
                    log.warn("归档迁移文件失败 fileId={} billId={}", fileId, billId, e);
                }
            }
            // 3) 生成档案记录
            OpArchive a = new OpArchive();
            // 3. 补齐目录要素；编码镜像编号（由 insertWithArchiveNo 统一分配），所有迁移件登记到 related_ids。
            a.setArchiveType("BILL");
            a.setRefId(billId);
            a.setRefNo(bill.getBillNo());
            a.setTitle(bill.getTitle() == null ? bill.getBillNo() : bill.getTitle());
            a.setCompanyId(bill.getCompanyId());
            a.setProcInstId(bill.getProcInstId());
            a.setVoucherId(resolveVoucherId(billId, bill.getVoucherNo()));
            a.setPeriodYear(bill.getPeriodYear());
            a.setPeriodMonth(bill.getPeriodMonth());
            a.setArchiveYear(bill.getPeriodYear());
            if (bill.getPeriodYear() != null && bill.getPeriodMonth() != null) {
                a.setArchivePeriod(String.format("%04d-%02d", bill.getPeriodYear(), bill.getPeriodMonth()));
            }
            a.setFileId(moved.isEmpty() ? null : moved.get(0).getId());
            a.setRelatedIds(movedFileIdList(moved));
            // 快照与校验状态分离：本链路只登记待归档，校验结论由 FM_ARCHIVE 闭环重算后写入。
            a.setIntegrityStatus("UNKNOWN");
            a.setFilingUserId(userId);
            a.setFilingTime(now);
            a.setRetentionYears(10);
            // 到期销毁日期按档案年度、单据期间与保管年限统一计算，供销毁前置校验使用。
            a.setDestroyDate(ArchiveService.destroyDateOf(a.getArchiveYear(),
                    bill.getPeriodYear(), a.getRetentionYears()));
            // 本链路只迁移文件并登记待归档；归档结论与单据回写由 FM_ARCHIVE 审批闭环单点完成。
            a.setArchiveStatus("PENDING");
            a.setStatus(ArchiveService.dispositionOf(a.getArchiveStatus()));
            a.setCreateTime(now);
            a.setUpdateTime(now);
            // 非集中模式原件留原单位，集中模式保持为空。
            archiveService.applyPaperKeeperDefault(a);
            archiveService.insertWithArchiveNo(a, "BILL");
            // 档案主键入库后才算快照（id 是可区分要素），回写 integrity_hash
            String integrityHash = archiveIntegrityService.snapshot(a);
            OpArchive hashUpd = new OpArchive();
            hashUpd.setId(a.getId());
            hashUpd.setIntegrityHash(integrityHash);
            archiveMapper.updateById(hashUpd);
            a.setIntegrityHash(integrityHash);
            // 立卷即落卷内件行（件号 1）⇒ 卷有内容物，档案岗才能在「卷内目录」里复核
            archiveService.addVolumeItem(a.getId(), billId);
            // 4) 单据侧不前置回写"已归档"：审批在途期间单据保持 UNARCHIVED，
            //    终态与归档人由闭环单点写。审计改记"登记待归档"，不要留下未发生的跃迁。
            accountingAudit.recordAudit(TenantContext.getTenantId(), "ARCHIVE", billId, bill.getBillNo(), "exp_bill",
                    String.valueOf(billId), "UPDATE",
                    json(Collections.singletonMap("archiveStatus", bill.getArchiveStatus())),
                    json(Collections.singletonMap("archiveStatus", "PENDING")),
                    "影像归档立卷（案卷 " + a.getArchiveNo() + "）→ 待归档，终态待 FM_ARCHIVE 审批办结");
            count++;
        }
        // 整批均因已立卷跳过时返回原卷号，便于判断是否重复提交。
        if (count == 0 && !alreadyFiled.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "所选单据均已立卷，不得重复立卷；原档案卷号：" + String.join("、", alreadyFiled)
                            + "。如需重新立卷，请先处置原卷（删除登记或执行销毁）");
        }
        // 整批都因"实物未签收"被跳过时同样给出可行动理由
        if (count == 0 && alreadyFiled.isEmpty() && !unsignedBills.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "所选单据实物均未签收（delivery_status=UNSIGNED），归档前置未满足；请先完成实物签收。未签收单据："
                            + String.join("、", unsignedBills));
        }
        // 整批都因「电子凭证治理」被跳过：把冲突票与处置入口一并给出
        if (count == 0 && alreadyFiled.isEmpty() && !voucherBlockedBills.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "所选单据的电子凭证存在疑似重复归档或票面与入账不一致，归档前置未满足；"
                            + "请先在「电子凭证台账」处置后再归档。明细：" + String.join("；", voucherBlockedBills));
        }
        log.info("档案归档完成：{} 单，已立卷跳过 {} 单，实物未签收跳过 {} 单，电子凭证治理拦截 {} 单",
                count, alreadyFiled.size(), unsignedBills.size(), voucherBlockedBills.size());
        return count;
    }

    /**
     * 定时自动归档：通过 BillFacade 查询待归档单据，按租户上下文批量执行。
     * 每天凌晨 2:00 通过 {@code BillFacade.findPendingBillsForScheduledArchive()} 查询待归档单据，
     * 按租户上下文批量执行；人工归档按钮用于处理特殊情况。
     */
    @Scheduled(cron = "${archive.scheduled-archive.cron:0 0 2 * * ?}")
    public void scheduledArchive() {
        jobHeartbeatService.run("ArchiveService", () -> {
            log.info("定时自动归档开始");
            List<Long> tenantIds = resolveScheduledTenants();
            if (tenantIds.isEmpty()) {
                log.warn("定时自动归档：未解析到可执行租户，跳过本轮");
                return;
            }
            for (Long tenantId : tenantIds) {
                // 关键：findPendingBillsForScheduledArchive() 内部读 TenantContext.getTenantId()，
                // 必须先按租户建上下文，再查该租户的待归档单据。旧实现先查后分组，
                // 调度线程没有租户上下文，直接抛「TenantContext 未初始化」。
                try {
                    // 系统任务身份：调度线程没有登录用户，建卷后的“追加卷内件”会过卷级可见性
                    // （含密级闸门）。按匿名处理会把内部级档案判为不可读，导致建了卷却加不上件。
                    UserContext.runAsSystem(() -> TenantContext.callAs(tenantId, () -> {
                        List<BillArchiveDTO> pending = billFacade.findPendingBillsForScheduledArchive(200);
                        if (pending.isEmpty()) {
                            log.info("定时自动归档：租户 {} 无待归档单据", tenantId);
                            return;
                        }
                        List<Long> ids = pending.stream().map(BillArchiveDTO::getId).toList();
                        int archived = doArchive(ids);
                        log.info("定时归档租户 {}：候选 {} 单，归档 {} 单", tenantId, ids.size(), archived);
                    }));
                } catch (BizException e) {
                    // “候选单据均已立卷”是正常的去重结果，不是故障。若按 ERROR 记堆栈，
                    // 定时任务每天都会误报一次，运维会把真正的失败淹没在噪声里。
                    log.warn("定时归档租户 {} 本轮跳过：{}", tenantId, e.getMessage());
                } catch (Exception e) {
                    log.error("定时归档失败 tenantId={}", tenantId, e);
                }
            }
        });
    }

    /**
     * 解析定时归档要处理的租户。
     *
     * <p>调度线程无租户上下文，先用 {@link TenantContext#runIgnoreTenant} 跨租户读
     * {@code op_archive} 里出现过的 tenant_id；档案库为空时回退配置的默认租户。</p>
     */
    private List<Long> resolveScheduledTenants() {
        List<Long> tenants = new ArrayList<>();
        try {
            TenantContext.runIgnoreTenant(() -> tenants.addAll(archiveMapper.selectDistinctTenantIds()));
        } catch (Exception e) {
            log.warn("定时归档：读取租户清单失败，回退默认租户 {}", defaultTenantId, e);
        }
        if (tenants.isEmpty() && defaultTenantId != null && defaultTenantId > 0) {
            tenants.add(defaultTenantId);
        }
        return tenants.stream()
                .filter(java.util.Objects::nonNull)
                .filter(id -> id > 0)
                .distinct()
                .toList();
    }

    /**
     * 电子归档<b>立卷</b>：无纸质影像的电子单据（报销/付款/结算等 exp_bill 单据，
     * 影像状态 NONE/空）在审批通过（最终状态 APPROVED/PAID/CLOSED）后，
     * 由 {@code BillTerminalEventListener} 登记待归档目录（单据、凭证号与附件清单）。
     *
     * <p><b>状态约束</b>：本方法只写 {@code archive_status='PENDING'} 与保管轴镜像，
     * 不写归档终态、归档时间或单据归档标记，避免绕过 FM_ARCHIVE 复核。
     * 归档岗执行归档后，由 FM_ARCHIVE 审批闭环写入终态。
     *
     * <p>有影像的单据走 {@link #doArchive}。已归档或已有现有/在途档案目录的单据跳过，
     * 判重复用 {@code ArchiveService.findLiveVolumes}。
     * 使用 {@code REQUIRES_NEW}，确保最终状态事件在原事务提交后独立写入档案数据。</p>
     *
     * @return 1=已登记待归档档案；0=跳过（不存在/已归档/已立卷）
     */
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRES_NEW)
    public int eArchiveBill(Long billId) {
        if (billId == null) {
            return 0;
        }
        BillArchiveDTO bill = billFacade.findBillForArchive(billId);
        if (bill == null) {
            return 0;
        }
        // 去重1：单据已归档（可能是人工/定时链路先到）
        if ("ARCHIVED".equals(bill.getArchiveStatus())) {
            return 0;
        }
        // 归档前置校验与 doArchive 同一把尺——实物未签收（UNSIGNED）时不得登记待归档，
        // 防「签收沦为事后补章」；事件语义按跳过并记日志处理（不抛异常），NULL=历史未纳管放行。
        // 非集中管理公司无实物流，UNSIGNED 不构成阻断（与 doArchive 同一把尺）
        if ("UNSIGNED".equals(bill.getDeliveryStatus())
                && !accountingMode.isNonCentralArchive(TenantContext.getTenantId(), bill.getCompanyId())) {
            log.info("电子归档跳过: 单据 {} 实物未签收（delivery_status=UNSIGNED），归档前置未满足", bill.getBillNo());
            return 0;
        }
        // 电子凭证治理闸（与 doArchive 同一把尺）：事件语义按跳过记日志，不抛异常打断审批收尾。
        List<String> gateIssues = voucherGovernance.findGateIssues(java.util.Collections.emptySet(),
                bill.getVoucherNo() == null ? java.util.Collections.emptySet()
                        : java.util.Set.of(bill.getVoucherNo()));
        if (!gateIssues.isEmpty()) {
            log.info("电子归档跳过: 单据 {} 电子凭证治理未通过：{}", bill.getBillNo(), gateIssues);
            return 0;
        }
        // 仅电子单据（无纸质影像）走本链路；有影像的单据交还原影像归档链路
        String imageStatus = bill.getImageStatus();
        if ("PARTIAL".equals(imageStatus) || "COMPLETE".equals(imageStatus)) {
            log.info("电子归档跳过: 单据 {} 存在影像（{}），走影像归档链路", bill.getBillNo(), imageStatus);
            return 0;
        }
        // 去重2：同一单据已有<b>现有/在途</b>档案目录行（BILL/EXPENSE/PAYMENT 三类 ref 均指向本单据，
        // 含历史人工立卷）→ 不再重复登记，也绝不代写单据归档标记（归档最终状态只能由审批闭环产生）。
        // 现有/在途卷判重与三条立卷入口一致；事件重复触发时跳过且不中断。
        List<OpArchive> existingVolumes = archiveService.findLiveVolumes(billId, "BILL");
        if (!existingVolumes.isEmpty()) {
            log.info("电子归档跳过: 单据 {} 已存在在册/在途档案目录记录 {} 行（{}），待归档登记不重复落，归档终态由 FM_ARCHIVE 审批闭环回写",
                    bill.getBillNo(), existingVolumes.size(),
                    existingVolumes.stream().map(v -> v.getArchiveNo() == null ? ("档案#" + v.getId()) : v.getArchiveNo())
                            .collect(Collectors.joining("、")));
            return 0;
        }
        Long userId = null;
        try {
            LoginUser u = UserContext.get();
            userId = u == null ? null : u.getUserId();
        } catch (Exception ignored) { /* 定时/事件上下文无用户 */ }
        LocalDateTime now = LocalDateTime.now();
        // 附件清单（电子附件原地保留，不做影像区迁移——无纸件无影像迁移语义）
        List<Long> attachFileIds = billFacade.getAttachFileIdsByBillId(billId);
        String relatedIds = attachFileIds.stream().map(String::valueOf)
                .collect(Collectors.joining(","));
        OpArchive a = new OpArchive();
        a.setTenantId(TenantContext.getTenantId());
        // 编码、年度与期间同时补齐，避免目录列相互缺失（编号由 insertWithArchiveNo 统一分配）。
        a.setArchiveType("BILL");
        a.setRefId(billId);
        a.setBillId(billId);
        a.setRefNo(bill.getBillNo());
        a.setTitle(bill.getTitle() == null ? bill.getBillNo() : bill.getTitle());
        a.setCompanyId(bill.getCompanyId());
        a.setProcInstId(bill.getProcInstId());
        a.setVoucherId(resolveVoucherId(billId, bill.getVoucherNo()));
        a.setPeriodYear(bill.getPeriodYear());
        a.setPeriodMonth(bill.getPeriodMonth());
        a.setArchiveYear(bill.getPeriodYear());
        if (bill.getPeriodYear() != null && bill.getPeriodMonth() != null) {
            a.setArchivePeriod(String.format("%04d-%02d", bill.getPeriodYear(), bill.getPeriodMonth()));
        }
        a.setRelatedIds(relatedIds.isEmpty() ? null : relatedIds);
        a.setFilingUserId(userId);
        a.setFilingTime(now);
        a.setRetentionYears(10);
        // 审批通过仅登记待归档，不写 archived_at 或单据归档标记；status 由 archiveStatus 同源派生。
        a.setArchiveStatus("PENDING");
        a.setStatus(ArchiveService.dispositionOf(a.getArchiveStatus()));
        a.setIntegrityStatus("SKIP");
        String voucherInfo = bill.getVoucherNo() == null || bill.getVoucherNo().isBlank()
                ? "无凭证" : ("凭证号 " + bill.getVoucherNo());
        a.setRemark("电子归档立卷（无纸质件，审批通过自动登记为待归档，须执行归档经 FM_ARCHIVE 审批；附件 "
                + attachFileIds.size() + " 个；" + voucherInfo + "）");
        // 电子单据同样按非集中模式规则登记原件保管单位。
        archiveService.applyPaperKeeperDefault(a);
        archiveService.insertWithArchiveNo(a, "BILL");
        // 立卷即落卷内件行（件号 1），三条立卷入口同一把尺 ⇒ 卷内目录任何时候都有内容物可核
        archiveService.addVolumeItem(a.getId(), billId);
        log.info("电子归档立卷: 单据 {} → 档案 {}（附件 {} 个，{}）→ 待归档 PENDING，未置归档终态",
                bill.getBillNo(), a.getArchiveNo(), attachFileIds.size(), voucherInfo);
        // 审计记录档案目录登记，不记录未发生的单据归档跃迁。
        accountingAudit.recordAudit(TenantContext.getTenantId(), "ARCHIVE", billId, bill.getBillNo(), "op_archive",
                String.valueOf(a.getId()), "UPDATE",
                json(Collections.emptyMap()),
                json(Collections.singletonMap("archiveStatus", "PENDING")),
                "审批通过自动登记待归档案卷 " + a.getArchiveNo() + "（卷内 1 件，终态待 FM_ARCHIVE 审批办结）");
        return 1;
    }

    /* 单据归档终态由 ArchiveFacadeImpl.handleArchiveApproval 在 FM_ARCHIVE 审批闭环后单点回写。 */

    /**
     * 把本卷迁移进归档区的全部载体登记到 {@code related_ids}（CSV，列宽 1000）。
     *
     * <p>全部载体登记到 {@code related_ids}，保证完整性清单覆盖每个迁移件。
     * 超出列宽时按收集顺序截断并记 warn；无迁移件返回 null。</p>
     */
    static String movedFileIdList(List<SysFile> moved) {
        if (moved == null || moved.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (SysFile f : moved) {
            if (f == null || f.getId() == null) {
                continue;
            }
            String piece = (sb.length() == 0 ? "" : ",") + f.getId();
            if (sb.length() + piece.length() > 1000) {
                log.warn("档案载体清单超出 related_ids 列宽（1000），已截断：已记 {} 件/共 {} 件",
                        sb.toString().split(",").length, moved.size());
                break;
            }
            sb.append(piece);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /**
     * 解析来源凭证 ID（档案 ↔ 凭证关联的唯一入口）。
     *
     * <p>通过 {@code AccountingSystemPort} 按凭证号查询会计系统，命中时取 ID；
     * 查不到返回 null，不猜测关联。</p>
     *
     * @param billId    来源单据 ID
     * @param voucherNo 凭证号（可空）
     * @return 凭证 ID；查不到返回 null
     */
    private Long resolveVoucherId(Long billId, String voucherNo) {
        if (voucherNo == null || voucherNo.isBlank()) {
            return null;
        }
        try {
            VoucherBrief v = accountingVoucher.findVoucherByNo(TenantContext.getTenantId(), voucherNo);
            return v == null ? null : v.voucherId();
        } catch (Exception ex) {
            log.warn("解析凭证 {} 失败，留空不猜: {}", voucherNo, ex.getMessage());
            return null;
        }
    }

    /** 审计快照序列化（失败降级为 null，不阻断归档动作）。 */
    private static String json(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .writeValueAsString(o);
        } catch (Exception ex) {
            return null;
        }
    }
}
