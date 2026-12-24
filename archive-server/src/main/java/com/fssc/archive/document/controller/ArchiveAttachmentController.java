package com.fssc.archive.document.controller;

import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.service.ArchiveAttachmentService;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.datasource.FsscDataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 档案附件接口。
 *
 * <p>附件按件挂接（{@code itemId}），不传 {@code itemId} 时落卷级附件。
 * 件级/卷级的划分依据见 {@link ArchiveAttachment}。
 */
@RestController
@RequestMapping("/api/tenant/compliance/archive-attachment")
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveAttachmentController {

    private final ArchiveAttachmentService archiveAttachmentService;

    @RequiresPerm("compliance:archiveattachment:create")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "INSERT", desc = "新增档案附件")
    @PostMapping("/create")
    public Result<Long> create(@RequestBody Map<String, Object> req) {
        Long archiveId = req.get("archiveId") != null ? Long.valueOf(req.get("archiveId").toString()) : 0L;
        // itemId 可空：空 = 卷级附件（卷内目录/备考表/检测报告这类整卷共用物）
        Long itemId = req.get("itemId") != null && !req.get("itemId").toString().isBlank()
                ? Long.valueOf(req.get("itemId").toString()) : null;
        String fileType = req.get("fileType") != null ? req.get("fileType").toString() : "DOCUMENT";
        String fileName = req.get("fileName") != null ? req.get("fileName").toString() : "unknown";
        String fileUrl = req.get("fileUrl") != null ? req.get("fileUrl").toString() : null;
        Long fileSize = req.get("fileSize") != null ? Long.valueOf(req.get("fileSize").toString()) : null;
        String contentHash = req.get("contentHash") != null ? req.get("contentHash").toString() : null;
        String docRole = req.get("docRole") != null ? req.get("docRole").toString() : null;
        return Result.success(archiveAttachmentService.addAttachment(
                archiveId, itemId, fileType, fileName, fileUrl, fileSize, contentHash, docRole));
    }

    /** 全卷附件（件级按件号在前，卷级垫后）。 */
    @RequiresPerm("compliance:archiveattachment:list")
    @GetMapping("/by-archive/{archiveId}")
    public Result<List<ArchiveAttachment>> listByArchive(@PathVariable Long archiveId) {
        return Result.success(archiveAttachmentService.listByArchive(archiveId));
    }

    /** 某一件下的附件（卷内目录逐件展开用）。 */
    @RequiresPerm("compliance:archiveattachment:list")
    @GetMapping("/by-item/{archiveId}/{itemId}")
    public Result<List<ArchiveAttachment>> listByItem(@PathVariable Long archiveId,
                                                      @PathVariable Long itemId) {
        return Result.success(archiveAttachmentService.listByItem(archiveId, itemId));
    }

    /** 卷级附件（整卷共用物，不属于任何一件）。 */
    @RequiresPerm("compliance:archiveattachment:list")
    @GetMapping("/volume-level/{archiveId}")
    public Result<List<ArchiveAttachment>> listVolumeLevel(@PathVariable Long archiveId) {
        return Result.success(archiveAttachmentService.listVolumeLevel(archiveId));
    }

    /** 件内附件计数，供卷内目录一次渲染。 */
    @RequiresPerm("compliance:archiveattachment:list")
    @GetMapping("/count-by-item/{archiveId}")
    public Result<Map<Long, Integer>> countByItem(@PathVariable Long archiveId) {
        return Result.success(archiveAttachmentService.countByItem(archiveId));
    }

    /** 件内顺序调整：offset=-1 上移，1 下移。 */
    @RequiresPerm("compliance:archiveattachment:create")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "UPDATE", desc = "调整附件件内顺序")
    @PutMapping("/{id}/move")
    public Result<Void> move(@PathVariable Long id,
                             @RequestParam Long archiveId,
                             @RequestParam(defaultValue = "-1") int offset) {
        archiveAttachmentService.move(archiveId, id, offset);
        return Result.success();
    }

    /** 改件内角色（记账凭证/报销单/发票/合同/其他附件）。 */
    @RequiresPerm("compliance:archiveattachment:create")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "UPDATE", desc = "修改附件件内角色")
    @PutMapping("/{id}/role")
    public Result<Void> updateRole(@PathVariable Long id,
                                   @RequestParam Long archiveId,
                                   @RequestParam String docRole) {
        archiveAttachmentService.updateRole(archiveId, id, docRole);
        return Result.success();
    }

    /** 设置附件在件内的页区间（起页 + 页数；同时为空表示清除）。 */
    @RequiresPerm("compliance:archiveattachment:create")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "UPDATE", desc = "修改附件页区间")
    @PutMapping("/{id}/pages")
    public Result<Void> updatePages(@PathVariable Long id,
                                    @RequestParam Long archiveId,
                                    @RequestParam(required = false) Integer pageFrom,
                                    @RequestParam(required = false) Integer pageCount) {
        archiveAttachmentService.updatePages(archiveId, id, pageFrom, pageCount);
        return Result.success();
    }

    /** 角色字典，前端下拉直接用，避免两边各写一份中文名。 */
    @GetMapping("/roles")
    public Result<List<Map<String, String>>> roles() {
        return Result.success(ArchiveAttachmentService.roleOptions());
    }

    /** 回收站（30 天内软删除附件） */
    @RequiresPerm("compliance:archiveattachment:list")
    @GetMapping("/recycle")
    public Result<PageResult<ArchiveAttachment>> recycle(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        return Result.success(archiveAttachmentService.recyclePage(pageNum, pageSize));
    }

    /** 从回收站恢复附件（按原 ID 挂回案卷/件内） */
    @RequiresPerm("compliance:archiveattachment:create")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "UPDATE", desc = "恢复回收站附件")
    @PostMapping("/{id}/restore")
    public Result<Void> restore(@PathVariable Long id, @RequestParam Long archiveId) {
        archiveAttachmentService.restoreAttachment(archiveId, id);
        return Result.success();
    }

    /** 永久清除回收站附件（含物理文件/对象存储对象清理） */
    @RequiresPerm("compliance:archiveattachment:delete")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "DELETE", desc = "永久清除回收站附件")
    @DeleteMapping("/{id}/purge")
    public Result<Void> purge(@PathVariable Long id) {
        archiveAttachmentService.purgeAttachment(id);
        return Result.success();
    }

    @RequiresPerm("compliance:archiveattachment:list")
    @GetMapping("/{id}")
    public Result<ArchiveAttachment> getById(@PathVariable Long id) {
        return Result.success(archiveAttachmentService.getById(id));
    }

    @RequiresPerm("compliance:archiveattachment:delete")
    @OperLog(module = "ARCHIVE_ATTACHMENT", operType = "DELETE", desc = "删除档案附件")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        archiveAttachmentService.deleteAttachment(id);
        return Result.success();
    }
}
