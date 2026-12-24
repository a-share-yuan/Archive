package com.fssc.archive.voucher.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.voucher.dto.VoucherTraceVO;
import com.fssc.archive.voucher.service.VoucherTraceService;

import lombok.RequiredArgsConstructor;

/**
 * 凭证穿透控制器 —— 档案系统对外的<b>唯一业务入口</b>。
 *
 * <p>提供以下穿透入口：
 * <ul>
 *   <li>{@code GET /api/tenant/archive/voucher/{id}} —— 凭证 → 原始凭证 → 档案（含货架号）</li>
 *   <li>{@code GET /api/tenant/archive/voucher/by-no/{voucherNo}} —— 审计手上只有凭证号时</li>
 *   <li>{@code POST /api/tenant/archive/voucher/batch} —— 批量穿透（勾选一批凭证取证）</li>
 * </ul>
 *
 * <p><b>权限设计</b>：只读穿透用 {@code compliance:archive:list}，
 * 不单独新增权限码——审计 / 税务 / 政府会计拿到的就是"看电子凭证"的只读权，
 * 拿不到档案室管理权。
 */
@RestController
@RequestMapping("/api/tenant/archive/voucher")
@RequiredArgsConstructor
public class VoucherArchiveController {

    private final VoucherTraceService voucherTraceService;

    /**
     * 按凭证 ID 穿透。
     *
     * @param voucherId 凭证 ID
     * @return 凭证 → 原始凭证电子附件 → 档案信息（含货架号）
     */
    @GetMapping("/{voucherId}")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "凭证穿透查档案")
    public Result<VoucherTraceVO> trace(@PathVariable Long voucherId) {
        VoucherTraceVO vo = voucherTraceService.traceByVoucherId(voucherId);
        if (vo == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "凭证不存在：" + voucherId);
        }
        return Result.success(vo);
    }

    /**
     * 按凭证号穿透（审计手上只有凭证号时的入口）。
     *
     * @param voucherNo 凭证号
     * @return 穿透结果
     */
    @GetMapping("/by-no/{voucherNo}")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "按凭证号穿透查档案")
    public Result<VoucherTraceVO> traceByNo(@PathVariable String voucherNo) {
        VoucherTraceVO vo = voucherTraceService.traceByVoucherNo(voucherNo);
        if (vo == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "凭证不存在：" + voucherNo);
        }
        return Result.success(vo);
    }

    /**
     * 批量穿透（审计勾选一批凭证批量取证时用）。
     *
     * @param voucherIds 凭证 ID 集合
     * @return 穿透结果列表
     */
    @PostMapping("/batch")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "批量凭证穿透")
    public Result<List<VoucherTraceVO>> traceBatch(@RequestBody List<Long> voucherIds) {
        return Result.success(voucherTraceService.traceBatch(voucherIds));
    }
}
