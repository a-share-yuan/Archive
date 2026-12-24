package com.fssc.archive.document.controller;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.entity.ArchiveApproval;
import com.fssc.archive.document.service.ArchiveApprovalService;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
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

/**
 * 归档审批（本机）。
 *
 * <p>「执行归档」后卷进入 {@code ARCHIVING}，审批单落 {@code ar_archive_approval}；
 * 本控制器提供待审批池、单卷审批状态与本机签署。会计系统 FSSC 的流程回调仍走
 * {@code /api/inbound/flow-result}，两条链路幂等（谁先定论谁生效）。</p>
 */
@RestController
@RequestMapping("/api/tenant/compliance/archive-approval")
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveApprovalController {

    private final ArchiveApprovalService archiveApprovalService;

    /** 待审批池（status 为空取全部）：审批人进入「归档整理」时的待办清单 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:approve")
    @GetMapping("/list")
    public Result<List<ArchiveApproval>> list(@RequestParam(required = false) String status) {
        return Result.success(archiveApprovalService.list(status));
    }

    /** 单卷最新一轮审批（含历史轮次同端点）：立卷人只读查看「审批中／已驳回＋意见」 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/by-archive/{archiveId}")
    public Result<List<ArchiveApproval>> byArchive(@PathVariable Long archiveId) {
        return Result.success(archiveApprovalService.history(archiveId));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:approve")
    @GetMapping("/{id}")
    public Result<ArchiveApproval> getById(@PathVariable Long id) {
        return Result.success(archiveApprovalService.getById(id));
    }

    /**
     * 本机签署。审批人取登录态，请求体只带结论与意见；
     * 驳回时 remark 必填（≥5 字）。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:approve")
    @OperLog(module = "ARCHIVE_APPROVAL", operType = "UPDATE", desc = "归档审批签署")
    @PostMapping("/{id}/decide")
    public Result<ArchiveApproval> decide(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        boolean approved = req.get("approved") != null && Boolean.parseBoolean(req.get("approved").toString());
        String remark = req.get("remark") == null ? null : req.get("remark").toString();
        return Result.success(archiveApprovalService.decide(id, approved, remark));
    }
}
