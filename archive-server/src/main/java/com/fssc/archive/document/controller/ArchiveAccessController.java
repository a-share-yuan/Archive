package com.fssc.archive.document.controller;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.service.ArchiveAccessService;
import com.fssc.archive.document.service.ArchiveLocalFileService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.datasource.FsscDataSource;

import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.framework.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tenant/compliance/archive-access")
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveAccessController {

    private final ArchiveAccessService archiveAccessService;
    /** 借阅取阅：卷内清单与取流走档案域自己的腿，不复用「单据归属」白名单 */
    private final ArchiveService archiveService;
    private final ArchiveLocalFileService localFileService;
    private final AccountingSystemPort accounting;

    @RequiresPerm("compliance:archiveaccess:request")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "INSERT", desc = "申请档案调阅")
    @PostMapping("/request")
    public Result<Long> request(@RequestBody Map<String, Object> req) {
        Long archiveId = req.get("archiveId") != null ? Long.valueOf(req.get("archiveId").toString()) : 0L;
        String accessType = req.get("accessType") != null ? req.get("accessType").toString() : "READ";
        String reason = req.get("reason") != null ? req.get("reason").toString() : null;
        String accessMedium = req.get("accessMedium") != null ? req.get("accessMedium").toString() : "ELECTRONIC";
        // 申请人身份一律取登录态：请求体里的 requesterId 只作兼容字段，不能决定审计链上的“谁申请”
        Long requesterId = UserContext.getRequired().getUserId();
        return Result.success(archiveAccessService.requestAccess(
                archiveId, accessType, reason, requesterId, accessMedium));
    }

    @RequiresPerm("compliance:archiveaccess:approve")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "UPDATE", desc = "审批调阅申请")
    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id,
                                @RequestBody Map<String, Object> req) {
        // 审批人身份一律取登录态：请求体 approverId 只作兼容字段，不能把审批记到别人名下
        Long approverId = UserContext.getRequired().getUserId();
        boolean approved = req.get("approved") != null ? Boolean.parseBoolean(req.get("approved").toString()) : false;
        String remark = req.get("remark") == null ? null : req.get("remark").toString();
        archiveAccessService.approveAccess(id, approverId, approved, remark);
        return Result.success();
    }

    @RequiresPerm("compliance:archiveaccess:approve")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "UPDATE", desc = "授予档案访问")
    @PostMapping("/{id}/grant")
    public Result<Void> grant(@PathVariable Long id) {
        archiveAccessService.grantAccess(id);
        return Result.success();
    }

    @RequiresPerm("compliance:archiveaccess:list")
    @GetMapping("/by-archive/{archiveId}")
    public Result<List<ArchiveAccessLog>> listByArchive(@PathVariable Long archiveId) {
        return Result.success(archiveAccessService.listByArchive(archiveId));
    }

    @RequiresPerm("compliance:archiveaccess:list")
    @GetMapping("/my-requests")
    public Result<List<ArchiveAccessLog>> listMyRequests(@RequestParam(required = false) Long requesterId) {
        Long effectiveRequesterId = requesterId;
        if (effectiveRequesterId == null) {
            return Result.success(List.of());
        }
        return Result.success(archiveAccessService.listMyRequests(effectiveRequesterId));
    }

    @RequiresPerm("compliance:archiveaccess:list")
    @GetMapping("/pending")
    public Result<List<ArchiveAccessLog>> listPending() {
        return Result.success(archiveAccessService.listPendingApproval());
    }

    /**
     * 调阅申请分页（原 /pending 保留兼容）。
     * 加 status 入参（ALL=全部记录，PENDING/APPROVED/REJECTED=按状态）；
     * 默认值仍是 PENDING ⇒ 未显式传参的老调用方行为不变。
     */
    @RequiresPerm("compliance:archiveaccess:list")
    @GetMapping("/pending/page")
    public Result<PageResult<ArchiveAccessLog>> pagePending(@RequestParam(defaultValue = "1") long pageNum,
                                                            @RequestParam(defaultValue = "20") long pageSize,
                                                            @RequestParam(required = false, defaultValue = "PENDING") String status,
                                                            @RequestParam(required = false) String keyword) {
        return Result.success(archiveAccessService.pageApproval(status, keyword, pageNum, pageSize));
    }

    @RequiresPerm("compliance:archiveaccess:list")
    @GetMapping("/{id}")
    public Result<ArchiveAccessLog> getById(@PathVariable Long id) {
        return Result.success(archiveAccessService.getById(id));
    }

    @RequiresPerm("compliance:archiveaccess:delete")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "DELETE", desc = "删除调阅申请")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        archiveAccessService.delete(id);
        return Result.success();
    }

    // ───────────────────────── 借阅取阅（P3-06） ─────────────────────────

    /**
     * 调阅申请批准后，申请人打开该档案的卷内文件清单。
     *
     * <p><b>为什么不在前端直接调 {@code /compliance/archive/{id}/files}</b>：那个端点要
     * {@code compliance:archive:list}（＝档案岗），而借阅的意义正是让<b>没有档案岗权限</b>的人
     * 在批准后看一次。若为了这个按钮给申请人补档案岗权限，等于把「按件授权」变成「全库可读」，
     * 借阅审批就白批了。故这里用调阅申请自身当授权凭证。</p>
     *
     * <p>校验三件套：申请存在 → 状态 APPROVED → 调用人是申请人本人（或持档案岗权限的复核人）。
     * 首次通过时落 {@code accessed_at} 留痕，与「谁在什么时候看过哪一卷」对得上。</p>
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archiveaccess:request")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "OTHER", desc = "借阅查看卷内文件")
    @GetMapping("/{id}/files")
    public Result<List<Map<String, Object>>> accessFiles(@PathVariable Long id) {
        ArchiveAccessLog accessLog = requireGranted(id);
        archiveAccessService.markAccessed(id);

        List<Long> fileIds = new ArrayList<>();
        Map<Long, Integer> seqByFile = new LinkedHashMap<>();
        for (OpArchiveItem item : archiveService.listVolumeItems(accessLog.getArchiveId())) {
            if (item.getFileIds() == null || item.getFileIds().isBlank()) {
                continue;
            }
            for (String s : item.getFileIds().split(",")) {
                if (s.isBlank() || !s.trim().matches("\\d+")) {
                    continue;
                }
                Long fid = Long.valueOf(s.trim());
                fileIds.add(fid);
                seqByFile.put(fid, item.getSeqNo());
            }
        }
        Map<Long, SysFile> metadata = new HashMap<>();
        if (!fileIds.isEmpty()) {
            for (SysFile f : accounting.listFiles(TenantContext.getTenantId(), fileIds)) {
                metadata.put(f.getId(), f);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long fid : fileIds) {
            SysFile file = metadata.get(fid);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("fileId", fid);
            row.put("fileName", file == null ? null : file.getFileName());
            row.put("fileSize", file == null ? null : file.getFileSize());
            row.put("fileMd5", file == null ? null : file.getFileMd5());
            row.put("seqNo", seqByFile.get(fid));
            out.add(row);
        }
        out.addAll(localFileService.listLocalFiles(accessLog.getArchiveId()));
        return Result.success(out);
    }

    /**
     * 借阅取阅本系统上传的文件：仍以调阅申请为授权凭证，不额外要求档案岗权限。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archiveaccess:request")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "OTHER", desc = "借阅本机档案文件取流")
    @GetMapping("/{id}/local-files/{fileId}/download")
    public ResponseEntity<Resource> downloadAccessLocalFile(@PathVariable Long id,
                                                             @PathVariable Long fileId) {
        ArchiveAccessLog accessLog = requireGranted(id);
        archiveAccessService.markAccessed(id);
        ArchiveLocalFileService.LocalFileDownload download =
                localFileService.resolveDownload(accessLog.getArchiveId(), fileId);
        String encoded = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (download.inline() ? "inline" : "attachment") + "; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(download.contentType()))
                .body(download.resource());
    }

    /**
     * 借阅取阅的取流令牌：文件必须来自该调阅申请所属案卷的卷内清单。
     * 令牌由 {@code FileService} 签发，取流仍走既有 {@code /system/file/download?token=}，
     * 前端 FileViewer 零改动复用（与档案岗那条腿同源，只是授权依据换成调阅申请）。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archiveaccess:request")
    @OperLog(module = "ARCHIVE_ACCESS", operType = "OTHER", desc = "借阅卷内文件取流")
    @PostMapping("/{id}/files/{fileId}/token")
    public Result<String> accessFileToken(@PathVariable Long id, @PathVariable Long fileId) {
        ArchiveAccessLog accessLog = requireGranted(id);
        boolean owned = false;
        for (OpArchiveItem item : archiveService.listVolumeItems(accessLog.getArchiveId())) {
            if (item.getFileIds() == null || item.getFileIds().isBlank()) {
                continue;
            }
            for (String s : item.getFileIds().split(",")) {
                if (s.trim().equals(String.valueOf(fileId))) {
                    owned = true;
                    break;
                }
            }
        }
        if (!owned) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "该文件不在此调阅申请所属案卷的卷内清单里，无权调取");
        }
        String token = accounting.createDownloadToken(TenantContext.getTenantId(), fileId);
        if (token == null || token.isBlank()) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "取流令牌签发失败，请稍后重试或联系管理员");
        }
        return Result.success(token);
    }

    /**
     * 借阅取阅授权闸：申请存在、已批准、已由档案岗授予访问，
     * 且调用人为申请人本人或持档案岗查看权限的复核人。拒绝时返回明确的权限原因。
     *
     * <p><b>为什么“批准”之外还要“授予”</b>：审批回答“这份调阅该不该放”，授予回答
     * “现在可以放”。两者合并会让页面上的【授予访问】变成装饰按钮，审批人误以为还有一道
     * 授权控制。故授予单独落 {@code granted_at/granted_by}，此处以它作硬闸门。</p>
     */
    private ArchiveAccessLog requireGranted(Long accessLogId) {
        ArchiveAccessLog accessLog = archiveAccessService.getById(accessLogId);
        if (!"APPROVED".equalsIgnoreCase(String.valueOf(accessLog.getApprovalStatus()))) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "调阅申请尚未批准（当前状态：" + accessLog.getApprovalStatus() + "），不能查看档案内容");
        }
        if (accessLog.getGrantedAt() == null) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "调阅申请已批准但尚未授予访问，请联系档案岗完成【授予访问】后再查看");
        }
        Long me = UserContext.getRequired().getUserId();
        boolean owner = accessLog.getRequesterId() != null && accessLog.getRequesterId().equals(me);
        boolean archivist = UserContext.getRequired().getPerms() != null
                && UserContext.getRequired().getPerms().contains("compliance:archive:list");
        if (!owner && !archivist) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "仅调阅申请人本人可查看档案内容；如需查阅请自行发起调阅申请");
        }
        return accessLog;
    }
}