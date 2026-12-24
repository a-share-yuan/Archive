package com.fssc.archive.lifecycle.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.service.ArchiveLocalFileService;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;

import lombok.RequiredArgsConstructor;

/**
 * 提交单附件（收集托盘）上传、浏览、取流与删除。
 *
 * <p>附件只允许在提交单待整理阶段增删；转卷后保留查阅能力。</p>
 */
@RestController
@RequestMapping("/api/tenant/archive/lifecycle/intake/submissions")
@RequiredArgsConstructor
public class ArchiveSubmissionFileController {

    private final ArchiveLocalFileService localFileService;

    @GetMapping("/{id}/files")
    @RequiresPerm("compliance:archive:list")
    public Result<List<Map<String, Object>>> files(@PathVariable Long id) {
        return Result.success(localFileService.listSubmissionFiles(id));
    }

    @PostMapping("/{id}/files")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "提交单上传附件")
    public Result<Map<String, Object>> upload(@PathVariable Long id,
                                              @RequestParam("file") MultipartFile file) {
        return Result.success(localFileService.uploadSubmission(id, file));
    }

    @GetMapping("/{id}/files/{fileId}/download")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "OTHER", desc = "提交单附件取流")
    public ResponseEntity<Resource> download(@PathVariable Long id, @PathVariable Long fileId) {
        ArchiveLocalFileService.LocalFileDownload download =
                localFileService.resolveSubmissionDownload(id, fileId);
        String encoded = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (download.inline() ? "inline" : "attachment") + "; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(download.contentType()))
                .body(download.resource());
    }

    @DeleteMapping("/{id}/files/{fileId}")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "提交单删除附件")
    public Result<Void> delete(@PathVariable Long id, @PathVariable Long fileId) {
        localFileService.deleteSubmissionFile(id, fileId);
        return Result.success();
    }
}