package com.fssc.archive.document.controller;

import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.ArArchiveAppraisal;
import com.fssc.archive.document.service.ArchiveDestroyService;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.datasource.FsscDataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tenant/compliance/archive-destroy")
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveDestroyController {

    private final ArchiveDestroyService archiveDestroyService;

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:create")
    @OperLog(module = "ARCHIVE_DESTROY", operType = "INSERT", desc = "登记到期价值研判")
    @PostMapping("/{archiveId}/appraisals")
    public Result<ArArchiveAppraisal> appraise(@PathVariable Long archiveId,
                                               @RequestBody Map<String, Object> req) {
        Integer extendYears = req.get("extendYears") == null
                ? null : Integer.valueOf(req.get("extendYears").toString());
        return Result.success(archiveDestroyService.appraise(archiveId,
                req.get("decision") == null ? null : req.get("decision").toString(),
                req.get("opinion") == null ? null : req.get("opinion").toString(), extendYears));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:list")
    @GetMapping("/{archiveId}/appraisals")
    public Result<List<ArArchiveAppraisal>> appraisals(@PathVariable Long archiveId) {
        return Result.success(archiveDestroyService.listAppraisals(archiveId));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:create")
    @OperLog(module = "ARCHIVE_DESTROY", operType = "INSERT", desc = "创建档案销毁申请")
    @PostMapping("/create")
    public Result<Long> create(@RequestBody Map<String, Object> req) {
        List<Long> archiveIds = req.get("archiveIds") != null ? ((List<Integer>) req.get("archiveIds")).stream().map(Long::valueOf).toList() : List.of();
        String reason = req.get("reason") != null ? req.get("reason").toString() : "";
        // 申请人一律取登录态：请求体 applicantId 只作兼容字段，不能把申请记到别人名下
        Long applicantId = com.fssc.archive.framework.security.UserContext.getRequired().getUserId();
        return Result.success(archiveDestroyService.createDestroyRequest(archiveIds, reason, applicantId));
    }

    @SuppressWarnings("unchecked")
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:approve")
    @OperLog(module = "ARCHIVE_DESTROY", operType = "UPDATE", desc = "审批档案销毁申请")
    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id,
                                @RequestBody Map<String, Object> req) {
        // 审批人一律取登录态：请求体 approverId 只作兼容字段，不能把签署记到别人名下
        Long approverId = com.fssc.archive.framework.security.UserContext.getRequired().getUserId();
        boolean approved = req.get("approved") != null ? Boolean.parseBoolean(req.get("approved").toString()) : false;
        String remark = req.get("remark") == null ? null : req.get("remark").toString();
        archiveDestroyService.approveDestroy(id, approverId, approved, remark);
        return Result.success();
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:execute")
    @OperLog(module = "ARCHIVE_DESTROY", operType = "DELETE", desc = "执行档案销毁")
    @PostMapping("/{id}/execute")
    public Result<Void> execute(@PathVariable Long id) {
        archiveDestroyService.executeDestroy(id);
        return Result.success();
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:list")
    @GetMapping("/list")
    public Result<List<ArchiveDestroyApproval>> list(@RequestParam(required = false) String approvalStatus) {
        return Result.success(archiveDestroyService.listByStatus(approvalStatus));
    }

    /** 销毁申请分页（原 /list 保留兼容） */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:list")
    @GetMapping("/list/page")
    public Result<PageResult<ArchiveDestroyApproval>> page(@RequestParam(required = false) String approvalStatus,
                                                           @RequestParam(defaultValue = "1") long pageNum,
                                                           @RequestParam(defaultValue = "20") long pageSize,
                                                           @RequestParam(required = false) String keyword) {
        return Result.success(archiveDestroyService.pageByStatus(approvalStatus, keyword, pageNum, pageSize));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archivedestroy:list")
    @GetMapping("/{id}")
    public Result<ArchiveDestroyApproval> getById(@PathVariable Long id) {
        return Result.success(archiveDestroyService.getById(id));
    }
}
