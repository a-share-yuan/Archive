package com.fssc.archive.rule.controller;

import java.util.List;
import java.util.Map;
import java.util.Base64;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.cataloging.CatalogingAssistRequest;
import com.fssc.archive.cataloging.CatalogingAssistService;
import com.fssc.archive.cataloging.CatalogingSuggestion;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.rule.entity.ArArchiveMetadata;
import com.fssc.archive.rule.entity.ArArchiveNoRule;
import com.fssc.archive.rule.entity.ArMetadataTemplate;
import com.fssc.archive.rule.service.ArchiveMetadataService;
import com.fssc.archive.rule.service.ArchiveNoService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/tenant/archive/metadata")
@RequiredArgsConstructor
public class ArchiveMetadataController {

    private final ArchiveMetadataService metadataService;
    private final ArchiveNoService archiveNoService;
    private final CatalogingAssistService catalogingAssistService;

    /**
     * 智能著录辅助：返回发票要素建议，全部标记待确认；本接口不写任何业务表。
     */
    @PostMapping("/assist/suggest")
    @RequiresPerm("compliance:archive:create")
    public Result<CatalogingSuggestion> suggestMetadata(@RequestBody CatalogingAssistRequest request) {
        byte[] content = null;
        String encoded = request.contentBase64();
        if (encoded != null && !encoded.isBlank()) {
            if (encoded.length() > 14_000_000) {
                throw new BizException(ErrorCode.PARAM_INVALID, "文件不能超过 10MB");
            }
            try {
                content = Base64.getDecoder().decode(encoded);
            } catch (IllegalArgumentException error) {
                throw new BizException(ErrorCode.PARAM_INVALID, "文件内容不是合法 Base64");
            }
        }
        return Result.success(catalogingAssistService.suggest(request.fileName(), request.text(), content));
    }

    @GetMapping("/templates")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArMetadataTemplate>> templates(@RequestParam(required = false) String bizType) {
        return Result.success(metadataService.listTemplates(bizType));
    }

    @PostMapping("/templates")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "新增档案元数据模板")
    public Result<Long> createTemplate(@RequestBody ArMetadataTemplate template) {
        return Result.success(metadataService.saveTemplate(template));
    }

    @PutMapping("/templates")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "更新档案元数据模板")
    public Result<Long> updateTemplate(@RequestBody ArMetadataTemplate template) {
        return Result.success(metadataService.saveTemplate(template));
    }

    @DeleteMapping("/templates/{id}")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "删除档案元数据模板")
    public Result<Void> deleteTemplate(@PathVariable Long id) {
        metadataService.deleteTemplate(id);
        return Result.success();
    }

    @GetMapping("/archive/{archiveId}")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArArchiveMetadata>> archiveMetadata(@PathVariable Long archiveId) {
        return Result.success(metadataService.listByArchive(archiveId));
    }

    @PutMapping("/archive/{archiveId}")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "维护档案元数据")
    public Result<Void> saveArchiveMetadata(@PathVariable Long archiveId, @RequestBody Map<String, String> values) {
        metadataService.saveValues(archiveId, values);
        return Result.success();
    }

    @GetMapping("/archive-no-rules")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArArchiveNoRule>> archiveNoRules(@RequestParam(required = false) String bizType) {
        return Result.success(archiveNoService.list(bizType));
    }

    @PostMapping("/archive-no-rules")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "新增档号规则")
    public Result<Long> createArchiveNoRule(@RequestBody ArArchiveNoRule rule) {
        return Result.success(archiveNoService.save(rule));
    }

    @PutMapping("/archive-no-rules")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "更新档号规则")
    public Result<Long> updateArchiveNoRule(@RequestBody ArArchiveNoRule rule) {
        return Result.success(archiveNoService.save(rule));
    }

    @DeleteMapping("/archive-no-rules/{id}")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "删除档号规则")
    public Result<Void> deleteArchiveNoRule(@PathVariable Long id) {
        archiveNoService.delete(id);
        return Result.success();
    }

    @GetMapping("/archive-no-rules/preview")
    @RequiresPerm("compliance:archive:list")
    public Result<String> previewArchiveNo(@RequestParam String template,
                                           @RequestParam(required = false) String bizType,
                                           @RequestParam(required = false) Integer year,
                                           @RequestParam(required = false) Integer retentionYears,
                                           @RequestParam(required = false) String fondNo,
                                           @RequestParam(required = false) String catalogNo) {
        return Result.success(archiveNoService.preview(template, bizType, year, retentionYears, fondNo, catalogNo));
    }
}
