package com.fssc.archive.logistics.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.logistics.entity.ArLogistics;
import com.fssc.archive.logistics.service.ArchiveLogisticsService;

import lombok.RequiredArgsConstructor;

/** 实物物流单端点（借阅邮寄 / 移交 / 销毁出库）。 */
@RestController
@RequestMapping("/api/tenant/compliance/logistics")
@RequiredArgsConstructor
public class ArchiveLogisticsController {

    private final ArchiveLogisticsService logisticsService;

    @PostMapping
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE_LOGISTICS", operType = "CREATE", desc = "登记实物物流单")
    public Result<ArLogistics> create(@RequestBody Map<String, Object> body) {
        return Result.success(logisticsService.create(body));
    }

    @GetMapping("/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArLogistics>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String keyword) {
        return Result.success(logisticsService.page(pageNum, pageSize, status, bizType, keyword));
    }

    @GetMapping("/{id}")
    @RequiresPerm("compliance:archive:list")
    public Result<ArLogistics> detail(@PathVariable Long id) {
        return Result.success(logisticsService.require(id));
    }

    @PostMapping("/{id}/transition")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE_LOGISTICS", operType = "UPDATE", desc = "推进实物物流状态")
    public Result<ArLogistics> transition(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return Result.success(logisticsService.transition(id, body));
    }
}
