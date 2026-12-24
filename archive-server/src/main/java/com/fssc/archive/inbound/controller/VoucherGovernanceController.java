package com.fssc.archive.inbound.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.inbound.service.VoucherChangeLogService.BizType;
import com.fssc.archive.inbound.service.VoucherDedupService;
import com.fssc.archive.inbound.service.VoucherGovernanceService;
import com.fssc.archive.inbound.service.VoucherReconcileService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 电子凭证治理端点：变更留痕、票面/入账比对、重复票处置。
 *
 * <p>权限口径：读用 {@code compliance:archive:list}，写用 {@code compliance:archive:create}
 * （档案岗既有权限）。<b>刻意不新增权限点</b>——新权限点需要同步给每个租户的自定义角色授权，
 * 否则上线当天管理员点按钮就 403；档案岗本来就有「建/改档案要素」的职责，语义可覆盖。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/inbound/admin/voucher")
@RequiredArgsConstructor
public class VoucherGovernanceController {

    private final VoucherGovernanceService governance;
    private final VoucherReconcileService reconcile;
    private final VoucherDedupService dedup;

    /** 变更历史 + 哈希链校验结果。 */
    @GetMapping("/{bizType}/{id}/changes")
    @RequiresPerm("compliance:archive:list")
    @RequiresFeature("FSSC_ARCHIVE")
    public Result<Map<String, Object>> changes(@PathVariable String bizType, @PathVariable Long id) {
        return Result.success(governance.changes(parseType(bizType), id));
    }

    /** 人工修正票面要素（必填原因），自动重跑查重与比对。 */
    @PostMapping("/{bizType}/{id}/correct")
    @RequiresPerm("compliance:archive:create")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "UPDATE", desc = "人工修正票面要素（留痕）")
    public Result<Map<String, Object>> correct(@PathVariable String bizType, @PathVariable Long id,
                                               @RequestBody CorrectRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        return Result.success(governance.correct(parseType(bizType), id, request.fields(), request.reason()));
    }

    /** 查看票面/入账比对结果。 */
    @GetMapping("/{bizType}/{id}/reconcile")
    @RequiresPerm("compliance:archive:list")
    @RequiresFeature("FSSC_ARCHIVE")
    public Result<Map<String, Object>> reconcileView(@PathVariable String bizType, @PathVariable Long id) {
        BizType type = parseType(bizType);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("list", reconcile.view(type, id));
        return Result.success(out);
    }

    /** 重新比对比对（现场调会计系统取凭证摘要）。 */
    @PostMapping("/{bizType}/{id}/reconcile/run")
    @RequiresPerm("compliance:archive:create")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "UPDATE", desc = "重跑票面与入账一致性比对")
    public Result<Map<String, Object>> reconcileRun(@PathVariable String bizType, @PathVariable Long id) {
        BizType type = parseType(bizType);
        VoucherReconcileService.Outcome outcome = reconcile.run(type, id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", outcome.status());
        out.put("list", reconcile.view(type, id));
        return Result.success(out);
    }

    /** 处置差异：CONFIRM（确认差异属实）/ IGNORE（规则不适用），说明必填。 */
    @PostMapping("/{bizType}/{id}/reconcile/handle")
    @RequiresPerm("compliance:archive:create")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "UPDATE", desc = "处置票面入账差异")
    public Result<Map<String, Object>> reconcileHandle(@PathVariable String bizType, @PathVariable Long id,
                                                       @RequestBody HandleRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        BizType type = parseType(bizType);
        VoucherReconcileService.Outcome outcome =
                reconcile.handle(type, id, request.action(), request.remark());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", outcome.status());
        out.put("list", reconcile.view(type, id));
        return Result.success(out);
    }

    /** 重跑查重。 */
    @PostMapping("/{bizType}/{id}/dedup/recheck")
    @RequiresPerm("compliance:archive:create")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "UPDATE", desc = "重跑重复票查重")
    public Result<Map<String, Object>> dedupRecheck(@PathVariable String bizType, @PathVariable Long id) {
        VoucherDedupService.DedupResult result = governance.recheckDedup(parseType(bizType), id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", result.status());
        out.put("hitId", result.hitId());
        out.put("message", result.message());
        return Result.success(out);
    }

    /** 人工确认「非重复」，归档放行。 */
    @PostMapping("/{bizType}/{id}/dedup/confirm")
    @RequiresPerm("compliance:archive:create")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "UPDATE", desc = "确认非重复票")
    public Result<Void> dedupConfirm(@PathVariable String bizType, @PathVariable Long id,
                                     @RequestBody(required = false) ConfirmRequest request) {
        String remark = request == null ? null : request.remark();
        if (remark == null || remark.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "确认非重复必须填写依据");
        }
        BizType type = parseType(bizType);
        if (type == BizType.STANDARD_VOUCHER) {
            dedup.confirmStandard(id, remark);
        } else {
            dedup.confirmInvoice(id, remark);
        }
        return Result.success(null);
    }

    /** 疑似重复队列。 */
    @GetMapping("/suspect")
    @RequiresPerm("compliance:archive:list")
    @RequiresFeature("FSSC_ARCHIVE")
    public Result<Map<String, Object>> suspectQueue() {
        return Result.success(governance.suspectQueue());
    }

    private static BizType parseType(String value) {
        if (value == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "bizType 不能为空");
        }
        try {
            return BizType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException error) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "bizType 仅支持 STANDARD_VOUCHER 或 EINVOICE");
        }
    }

    public record CorrectRequest(Map<String, Object> fields, String reason) {
    }

    public record HandleRequest(String action, String remark) {
    }

    public record ConfirmRequest(String remark) {
    }
}
