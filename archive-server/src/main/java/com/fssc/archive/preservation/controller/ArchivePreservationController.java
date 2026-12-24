package com.fssc.archive.preservation.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import com.fssc.archive.preservation.entity.ArIntegrityInspection;
import com.fssc.archive.preservation.entity.ArIntegrityInspectionItem;
import com.fssc.archive.preservation.entity.ArPreservationCheck;
import com.fssc.archive.preservation.entity.ArPreservationTask;
import com.fssc.archive.preservation.service.ArchivePreservationService;

import lombok.RequiredArgsConstructor;

/** 长期保存与完整性巡检端点。 */
@RestController
@RequestMapping("/api/tenant/archive")
@RequiredArgsConstructor
public class ArchivePreservationController {

    private final ArchivePreservationService preservationService;

    // ---------- 长期保存 ----------

    @PostMapping("/preservation/tasks")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "OTHER", desc = "执行长期保存")
    public Result<ArPreservationTask> runPreservation(@RequestBody(required = false) Map<String, Object> body) {
        Integer year = body == null || body.get("year") == null ? null
                : Integer.valueOf(body.get("year").toString());
        List<Long> ids = null;
        if (body != null && body.get("archiveIds") instanceof List<?> list) {
            ids = list.stream().map(item -> Long.valueOf(item.toString())).toList();
        }
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        return Result.success(preservationService.runPreservation(year, ids, remark));
    }

    @GetMapping("/preservation/tasks/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArPreservationTask>> preservationTasks(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.success(preservationService.pageTasks(pageNum, pageSize));
    }

    @GetMapping("/preservation/tasks/{id}/checks")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArPreservationCheck>> preservationChecks(
            @PathVariable Long id,
            @RequestParam(required = false) String result,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        return Result.success(preservationService.pageChecks(id, result, pageNum, pageSize));
    }

    @GetMapping("/preservation/tasks/{id}/export")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "导出长期保存报告")
    public ResponseEntity<byte[]> preservationExport(@PathVariable Long id) {
        return csv(preservationService.preservationCsv(id), "长期保存报告-" + id + ".csv");
    }

    // ---------- 完整性巡检 ----------

    @PostMapping("/integrity-inspection/tasks")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "OTHER", desc = "执行完整性巡检")
    public Result<ArIntegrityInspection> runInspection(
            @RequestBody(required = false) Map<String, Object> body) {
        String mode = body == null || body.get("mode") == null ? "FULL" : String.valueOf(body.get("mode"));
        return Result.success(preservationService.runInspection(mode));
    }

    @GetMapping("/integrity-inspection/tasks/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArIntegrityInspection>> inspectionTasks(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize) {
        return Result.success(preservationService.pageInspections(pageNum, pageSize));
    }

    @GetMapping("/integrity-inspection/tasks/{id}/items")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArIntegrityInspectionItem>> inspectionItems(
            @PathVariable Long id,
            @RequestParam(required = false) String result,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        return Result.success(preservationService.pageInspectionItems(id, result, pageNum, pageSize));
    }

    @GetMapping("/integrity-inspection/tasks/{id}/export")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "导出完整性巡检报告")
    public ResponseEntity<byte[]> inspectionExport(@PathVariable Long id) {
        return csv(preservationService.inspectionCsv(id), "完整性巡检报告-" + id + ".csv");
    }

    private ResponseEntity<byte[]> csv(byte[] bytes, String fileName) {
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }
}
