package com.fssc.archive.lifecycle.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.lifecycle.entity.ArchiveCarrier;
import com.fssc.archive.lifecycle.entity.ArBoxing;
import com.fssc.archive.lifecycle.entity.ArDestroySupervision;
import com.fssc.archive.lifecycle.entity.ArFascicle;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.entity.ArPrintJob;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.service.ArchiveBoxingService;
import com.fssc.archive.lifecycle.service.ArchiveCarrierService;
import com.fssc.archive.lifecycle.service.ArchiveFascicleService;
import com.fssc.archive.lifecycle.service.ArchiveHandoverService;
import com.fssc.archive.lifecycle.service.ArchiveIntakeService;
import com.fssc.archive.lifecycle.service.ArchiveLifecycleService;
import com.fssc.archive.lifecycle.service.ArchivePolicyService;
import com.fssc.archive.lifecycle.service.ArchiveSupervisionService;
import com.fssc.archive.shelf.service.ShelfService;

import lombok.RequiredArgsConstructor;

/**
 * 档案生命周期工作台 API —— 27 项需求的统一入口。
 *
 * <p>端点按流水线阶段组织（收集 → 整理 → 归档 → 入柜 → 利用 → 销毁），
 * 不是散落的"XX管理" CRUD。前端据此渲染一条带步骤条的流水线。
 */
@RestController
@RequestMapping("/api/tenant/archive/lifecycle")
@RequiredArgsConstructor
public class ArchiveLifecycleController {

    private final ArchiveLifecycleService lifecycleService;
    private final ArchiveService archiveService;
    private final ArchivePolicyService policyService;
    private final ArchiveIntakeService intakeService;
    private final ArchiveFascicleService fascicleService;
    private final ArchiveBoxingService boxingService;
    private final ArchiveCarrierService carrierService;
    private final ArchiveHandoverService handoverService;
    private final ArchiveSupervisionService supervisionService;
    private final ShelfService shelfService;

    // ==================== 阶段总览 ====================

    /** 档案当前阶段 + 允许下一步（前端步骤条数据源）。 */
    @GetMapping("/{archiveId}/stage")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> stage(@PathVariable Long archiveId) {
        return Result.success(lifecycleService.stageOf(archiveId));
    }

    /**
     * 手动推进阶段（仅白名单场景，正常应由业务动作触发）。
     *
     * <p>白名单只放「整理 / 退回整理 / 结束鉴定返回在架」这类允许人工补动作的跃迁：
     * <ul>
     *   <li>ARCHIVING 统一走归档入口 {@link ArchiveService#archive(Long)}——全量内容物/签收/凭证治理/四性校验
     *       + 发起 FM_ARCHIVE 审批流，不能只改状态不起流程（否则「提交归档审批」后无待办、卷卡死）；</li>
     *   <li>DISPOSING / DISPOSED 属销毁审批链（到期研判→双签→监销回执→执行）专用；IN_USE 属实物借出
     *       （必须存在在途借阅交接单）专用——一律禁止从本通用端点手工趋入。</li>
     * </ul>
     */
    @PostMapping("/{archiveId}/advance")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_LIFECYCLE", operType = "UPDATE", desc = "推进生命周期阶段")
    public Result<Void> advance(@PathVariable Long archiveId, @RequestBody Map<String, String> body) {
        String target = body == null ? null : body.get("target");
        if (ArchiveLifecycleService.ARCHIVING.equals(target)) {
            archiveService.archive(archiveId);
            return Result.success();
        }
        if (ArchiveLifecycleService.SUBMITTED.equals(target)
                || ArchiveLifecycleService.SORTED.equals(target)
                || ArchiveLifecycleService.SHELVED.equals(target)) {
            lifecycleService.advance(archiveId, target, body.get("reason"));
            return Result.success();
        }
        throw new BizException(ErrorCode.PARAM_INVALID,
                "该阶段不可通过手动推进接口变更：" + target
                        + "（销毁阶段须走销毁申请/审批/执行，借出阶段须走实物借出交接；本接口仅支持 SUBMITTED / SORTED / SHELVED / ARCHIVING）");
    }

    // ==================== 阶段一：收集 ====================

    /** FM1-1~FM1-6：从会计系统拉取待归档单据。 */
    @PostMapping("/intake/pull")
    @RequiresPerm("compliance:archive:create")
    public Result<List<Long>> pull(@RequestBody Map<String, Object> body) {
        String source = (String) body.get("sourceType");
        Long companyId = body.get("companyId") == null ? null : Long.valueOf(body.get("companyId").toString());
        Integer year = body.get("archiveYear") == null ? null : Integer.valueOf(body.get("archiveYear").toString());
        return Result.success(intakeService.pullPending(source, companyId, year));
    }

    /** 提交单列表。 */
    @GetMapping("/intake/submissions")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArSubmission>> submissions(@RequestParam(required = false) String sourceType,
                                                  @RequestParam(required = false) String status) {
        return Result.success(intakeService.list(sourceType, status));
    }

    /** 提交单详情。 */
    @GetMapping("/intake/submissions/{id}")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> submissionDetail(@PathVariable Long id) {
        return Result.success(intakeService.detail(id));
    }

    /** 提交单审核通过：事务提交后自动归集附件、预检并生成待归档卷。 */
    @PostMapping("/intake/{submissionId}/approve")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_INTAKE", operType = "UPDATE", desc = "提交单审核通过并自动归档预检")
    public Result<Long> approve(@PathVariable Long submissionId) {
        return Result.success(intakeService.approve(submissionId));
    }

    /** 提交单转档案卷（六源共用）。 */
    @PostMapping("/intake/{submissionId}/convert")
    @RequiresPerm("compliance:archive:create")
    public Result<Long> convert(@PathVariable Long submissionId) {
        return Result.success(intakeService.convertToArchive(submissionId));
    }

    /** FM3-1：报账单退回。 */
    @PostMapping("/intake/{submissionId}/return")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> returnBill(@PathVariable Long submissionId, @RequestBody Map<String, String> body) {
        intakeService.returnToSubmitter(submissionId, body.get("reason"));
        return Result.success();
    }

    /** 79号令政策判定（可单独调用做预检）。 */
    @PostMapping("/policy/decide")
    @RequiresPerm("compliance:archive:list")
    public Result<ArchivePolicyService.PolicyDecision> decide(@RequestBody Map<String, Object> body) {
        Integer year = Integer.valueOf(body.get("archiveYear").toString());
        String carrier = (String) body.get("carrierType");
        return Result.success(policyService.decide(year, carrier,
                Boolean.TRUE.equals(body.get("sourceReliable")),
                Boolean.TRUE.equals(body.get("processCompliant")),
                Boolean.TRUE.equals(body.get("elementsComplete")),
                Boolean.TRUE.equals(body.get("tamperProof")),
                Boolean.TRUE.equals(body.get("fullYearStart")),
                body.get("submissionId") == null ? null : Long.valueOf(body.get("submissionId").toString()),
                body.get("archiveId") == null ? null : Long.valueOf(body.get("archiveId").toString())));
    }

    // ==================== 阶段二：整理（分册 + 打印） ====================

    /** 自动分册（档案分册 / 发票分册自动识别）。 */
    @PostMapping("/{archiveId}/fascicles/generate")
    @RequiresPerm("compliance:archive:create")
    public Result<List<ArFascicle>> generateFascicles(@PathVariable Long archiveId,
                                                      @RequestBody(required = false) Map<String, Integer> body) {
        int per = body == null || body.get("itemsPerFascicle") == null ? 0 : body.get("itemsPerFascicle");
        return Result.success(fascicleService.generate(archiveId, per));
    }

    /** 列出分册。 */
    @GetMapping("/{archiveId}/fascicles")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArFascicle>> fascicles(@PathVariable Long archiveId) {
        return Result.success(fascicleService.listByArchive(archiveId));
    }

    /** 装订封册。 */
    @PostMapping("/fascicles/{fascicleId}/seal")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> seal(@PathVariable Long fascicleId) {
        fascicleService.seal(fascicleId);
        return Result.success();
    }

    /** 打印（封面/凭证/归档封面/分册清单/发票清单统一入口）。 */
    @PostMapping("/{archiveId}/print")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, String>> print(@PathVariable Long archiveId,
                                             @RequestBody Map<String, Object> body) {
        Long fascicleId = body.get("fascicleId") == null ? null : Long.valueOf(body.get("fascicleId").toString());
        String type = (String) body.get("printType");
        int copies = body.get("copies") == null ? 1 : Integer.parseInt(body.get("copies").toString());
        return Result.success(Map.of("printNo",
                fascicleService.print(archiveId, fascicleId, type, copies)));
    }

    /** 套打数据。 */
    @GetMapping("/{archiveId}/print-data")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> printData(@PathVariable Long archiveId,
                                                 @RequestParam(required = false) Long fascicleId) {
        return Result.success(fascicleService.printData(archiveId, fascicleId));
    }

    /** 打印历史。 */
    @GetMapping("/{archiveId}/print-jobs")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArPrintJob>> printJobs(@PathVariable Long archiveId) {
        return Result.success(fascicleService.listPrintJobs(archiveId));
    }

    // ==================== 阶段三：入库（装盒/库位/入柜） ====================

    /** 装盒/换盒：写入档案与档案盒的绑定关系。 */
    @PostMapping("/{archiveId}/boxing/bind")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> bindBox(@PathVariable Long archiveId, @RequestBody Map<String, Object> body) {
        Long boxId = body.get("boxId") == null ? null : Long.valueOf(body.get("boxId").toString());
        String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
        boxingService.bindToBox(archiveId, boxId, reason);
        return Result.success();
    }

    /** 出盒。 */
    @PostMapping("/{archiveId}/boxing/unbind")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> unbindBox(@PathVariable Long archiveId,
                                  @RequestBody(required = false) Map<String, Object> body) {
        String reason = body == null || body.get("reason") == null ? null : String.valueOf(body.get("reason"));
        boxingService.unbindFromBox(archiveId, reason);
        return Result.success();
    }

    /** 对卷当前所在盒封盒（SHELVED 阶段独立入口）。 */
    @PostMapping("/{archiveId}/boxing/seal")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> sealBox(@PathVariable Long archiveId) {
        boxingService.sealCurrentBox(archiveId);
        return Result.success();
    }

    /** 实物入柜（装盒+分配库位+封盒+推进 SHELVED）；电子载体不入盒，boxId 可为空。 */
    @PostMapping("/{archiveId}/shelve")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> shelve(@PathVariable Long archiveId, @RequestBody Map<String, Object> body) {
        Long boxId = body.get("boxId") == null ? null : Long.valueOf(body.get("boxId").toString());
        boxingService.shelve(archiveId, boxId, Boolean.TRUE.equals(body.get("seal")));
        return Result.success();
    }

    /** 取件定位（货架号、库房、排、列、层、盒号）；保留原路径兼容既有调用方。 */
    @GetMapping("/{archiveId}/shelf-code")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> shelfCode(@PathVariable Long archiveId) {
        return Result.success(shelfService.locationOf(archiveId));
    }

    /** 装箱历史。 */
    @GetMapping("/{archiveId}/boxing/history")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArBoxing>> boxingHistory(@PathVariable Long archiveId) {
        return Result.success(boxingService.history(archiveId));
    }

    // ==================== 载体件（电子原件/纸质原件/副本） ====================

    /** 载体件清单：库位只挂在纸质载体件上，电子件只给存储与备份信息。 */
    @GetMapping("/{archiveId}/carriers")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArchiveCarrier>> carriers(@PathVariable Long archiveId) {
        return Result.success(carrierService.list(archiveId));
    }

    /** 为电子卷登记纸质打印副本（可同时装盒）。 */
    @PostMapping("/{archiveId}/carriers/paper-copy")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "INSERT", desc = "登记纸质副本")
    public Result<ArchiveCarrier> addPaperCopy(@PathVariable Long archiveId,
                                               @RequestBody Map<String, Object> body) {
        return Result.success(carrierService.addPaperCopy(archiveId,
                number(body, "boxId"), text(body, "remark")));
    }

    /** 为纸质卷登记数字化副本。 */
    @PostMapping("/{archiveId}/carriers/electronic-copy")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "INSERT", desc = "登记数字化副本")
    public Result<ArchiveCarrier> addElectronicCopy(@PathVariable Long archiveId,
                                                    @RequestBody Map<String, Object> body) {
        return Result.success(carrierService.addElectronicCopy(archiveId,
                text(body, "storageSystem"), text(body, "storagePath"),
                text(body, "backupMediaNo"), text(body, "backupCycle"), text(body, "remark")));
    }

    /** 维护电子载体件的存储与备份信息。 */
    @PostMapping("/carriers/{carrierId}/storage")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "UPDATE", desc = "维护电子存储信息")
    public Result<ArchiveCarrier> updateCarrierStorage(@PathVariable Long carrierId,
                                                       @RequestBody Map<String, Object> body) {
        return Result.success(carrierService.updateStorage(carrierId,
                text(body, "storageSystem"), text(body, "storagePath"),
                text(body, "backupMediaNo"), text(body, "backupCycle")));
    }

    /** 纸质载体件装盒/换盒。 */
    @PostMapping("/carriers/{carrierId}/box")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "UPDATE", desc = "纸质载体装盒")
    public Result<ArchiveCarrier> bindCarrierBox(@PathVariable Long carrierId,
                                                 @RequestBody Map<String, Object> body) {
        return Result.success(carrierService.bindBox(carrierId, number(body, "boxId"), text(body, "reason")));
    }

    /** 纸质载体件出盒。 */
    @PostMapping("/carriers/{carrierId}/unbox")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "UPDATE", desc = "纸质载体现出盒")
    public Result<ArchiveCarrier> unbindCarrierBox(@PathVariable Long carrierId,
                                                   @RequestBody(required = false) Map<String, Object> body) {
        return Result.success(carrierService.unbindBox(carrierId, text(body, "reason")));
    }

    /** 撤销副本载体件（原件不可撤销）。 */
    @PostMapping("/carriers/{carrierId}/withdraw")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "UPDATE", desc = "撤销载体件")
    public Result<Void> withdrawCarrier(@PathVariable Long carrierId,
                                        @RequestBody(required = false) Map<String, Object> body) {
        carrierService.withdraw(carrierId, text(body, "reason"));
        return Result.success();
    }

    /** 确认历史迁移的副本载体件真实存在。 */
    @PostMapping("/carriers/{carrierId}/confirm")
    @RequiresPerm("compliance:archive:create")
    @com.fssc.archive.framework.log.OperLog(module = "ARCHIVE_CARRIER", operType = "UPDATE", desc = "确认载体件存在")
    public Result<ArchiveCarrier> confirmCarrier(@PathVariable Long carrierId,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        return Result.success(carrierService.confirm(carrierId, text(body, "remark")));
    }

    private static String text(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return String.valueOf(body.get(key));
    }

    private static Long number(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null || String.valueOf(body.get(key)).isBlank()) {
            return null;
        }
        return Long.valueOf(String.valueOf(body.get(key)));
    }

    // ==================== 阶段四：利用（借阅/归还/转移） ====================

    /** 实物借出。 */
    @PostMapping("/{archiveId}/handover/checkout")
    @RequiresPerm("compliance:archive:create")
    public Result<Long> checkout(@PathVariable Long archiveId, @RequestBody Map<String, Object> body) {
        return Result.success(handoverService.checkout(
                archiveId,
                body.get("accessLogId") == null ? null : Long.valueOf(body.get("accessLogId").toString()),
                (String) body.get("toParty"),
                body.get("custodianId") == null ? null : Long.valueOf(body.get("custodianId").toString()),
                body.get("borrowDays") == null ? null : Integer.valueOf(body.get("borrowDays").toString()),
                (String) body.get("remark")));
    }

    /** 实物归还。 */
    @PostMapping("/handover/{handoverId}/return")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> returnArchive(@PathVariable Long handoverId, @RequestBody Map<String, Object> body) {
        handoverService.returnArchive(handoverId, (String) body.get("condition"),
                (String) body.get("remark"),
                body.get("receiptFileId") == null ? null : Long.valueOf(body.get("receiptFileId").toString()));
        return Result.success();
    }

    /** 实物转移。 */
    @PostMapping("/{archiveId}/handover/transfer")
    @RequiresPerm("compliance:archive:create")
    public Result<Long> transfer(@PathVariable Long archiveId, @RequestBody Map<String, Object> body) {
        return Result.success(handoverService.transfer(archiveId,
                (String) body.get("fromParty"), (String) body.get("toParty"),
                body.get("newBoxId") == null ? null : Long.valueOf(body.get("newBoxId").toString()),
                (String) body.get("remark")));
    }

    /** 交接记录。 */
    @GetMapping("/{archiveId}/handovers")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArHandover>> handovers(@PathVariable Long archiveId) {
        return Result.success(handoverService.listByArchive(archiveId));
    }

    /** 逾期未归还清单。 */
    @GetMapping("/handovers/overdue")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArHandover>> overdue() {
        return Result.success(handoverService.overdueList());
    }

    // ==================== 阶段五：销毁监销 ====================

    /** 登记监销方案。 */
    @PostMapping("/destroy/{destroyId}/supervision")
    @RequiresPerm("compliance:archive:create")
    public Result<Long> planSupervision(@PathVariable Long destroyId,
                                        @RequestBody Map<String, Object> body) {
        List<Long> ids = new ArrayList<>();
        Object rawIds = body.get("supervisorIds");
        if (rawIds instanceof List<?> values) {
            for (Object value : values) {
                ids.add(Long.valueOf(value.toString()));
            }
        }
        return Result.success(supervisionService.plan(destroyId, ids,
                (String) body.get("method"), (String) body.get("location"),
                body.get("plannedCount") == null ? null : Integer.valueOf(body.get("plannedCount").toString()),
                (String) body.get("opinion")));
    }

    /** 上传销毁回执。 */
    @PostMapping("/destroy/supervision/{supervisionId}/receipt")
    @RequiresPerm("compliance:archive:create")
    public Result<Void> uploadReceipt(@PathVariable Long supervisionId,
                                      @RequestBody Map<String, Object> body) {
        supervisionService.receipt(supervisionId, (String) body.get("receiptNo"),
                body.get("actualCount") == null ? null : Integer.valueOf(body.get("actualCount").toString()),
                body.get("receiptFileId") == null ? null : Long.valueOf(body.get("receiptFileId").toString()),
                (String) body.get("opinion"));
        return Result.success();
    }

    /** 监销记录。 */
    @GetMapping("/destroy/{destroyId}/supervisions")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArDestroySupervision>> supervisions(@PathVariable Long destroyId) {
        return Result.success(supervisionService.listByDestroy(destroyId));
    }

    /** 当前销毁申请关联卷内可供选择为回执的文件。 */
    @GetMapping("/destroy/{destroyId}/receipt-files/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<Map<String, Object>>> receiptFiles(
            @PathVariable Long destroyId,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) List<Long> fileIds) {
        return Result.success(supervisionService.receiptFilesPage(
                destroyId, pageNum, pageSize, keyword, fileIds));
    }

    /** 回执是否齐备（前端据此禁用"执行销毁"按钮）。 */
    @GetMapping("/destroy/{destroyId}/receipt-ready")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Boolean>> receiptReady(@PathVariable Long destroyId) {
        return Result.success(Map.of("ready", supervisionService.isReceiptComplete(destroyId)));
    }
}
