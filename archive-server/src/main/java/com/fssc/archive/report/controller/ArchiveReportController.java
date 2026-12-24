package com.fssc.archive.report.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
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
import com.fssc.archive.report.entity.ArReportFile;
import com.fssc.archive.report.service.ArchiveReportService;

import lombok.RequiredArgsConstructor;

/**
 * 报表与清册端点。
 *
 * <p>生成走写权限并留痕，查询/下载走读权限；所有清册按租户隔离，不允许跨租户导出。</p>
 */
@RestController
@RequestMapping("/api/tenant/archive/reports")
@RequiredArgsConstructor
public class ArchiveReportController {

    private final ArchiveReportService reportService;

    /** 生成移交清册。 */
    @PostMapping("/transfer-list")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "生成移交清册")
    public Result<ArReportFile> transferList(@RequestBody Map<String, Object> body) {
        LocalDate from = parseDate(body.get("from"));
        LocalDate to = parseDate(body.get("to"));
        return Result.success(reportService.generateTransferList(from, to,
                text(body.get("fromParty")), text(body.get("toParty")), text(body.get("status"))));
    }

    /** 生成保管清册。 */
    @PostMapping("/holding-list")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "生成保管清册")
    public Result<ArReportFile> holdingList(@RequestBody Map<String, Object> body) {
        Integer year = body.get("year") == null ? null : Integer.valueOf(body.get("year").toString());
        Integer retention = body.get("retentionYears") == null ? null
                : Integer.valueOf(body.get("retentionYears").toString());
        return Result.success(reportService.generateHoldingList(year,
                text(body.get("archiveType")), retention));
    }

    /** 生成销毁清册。 */
    @PostMapping("/destroy-list")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "生成销毁清册")
    public Result<ArReportFile> destroyList(@RequestBody Map<String, Object> body) {
        return Result.success(reportService.generateDestroyList(text(body.get("destroyCode"))));
    }

    /** 清册生成记录分页。 */
    @GetMapping("/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArReportFile>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String reportType,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return Result.success(reportService.page(pageNum, pageSize, reportType,
                parseDate(from), parseDate(to)));
    }

    /** 下载清册文件（RFC 5987 中文文件名，下载前校验哈希）。 */
    @GetMapping("/{id}/download")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "下载清册文件")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        ArchiveReportService.DownloadResource download = reportService.resolveDownload(id);
        String encoded = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(new FileSystemResource(download.path()));
    }

    /** 年度统计指标。 */
    @GetMapping("/annual")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> annual(@RequestParam(defaultValue = "0") int year) {
        int target = year > 0 ? year : LocalDate.now().getYear();
        return Result.success(reportService.annual(target));
    }

    /** 年度报表导出 CSV（生成后直接下载）。 */
    @GetMapping("/annual/export")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "导出年度统计报表")
    public ResponseEntity<Resource> annualExport(@RequestParam(defaultValue = "0") int year) {
        int target = year > 0 ? year : LocalDate.now().getYear();
        ArReportFile file = reportService.exportAnnual(target);
        ArchiveReportService.DownloadResource download = reportService.resolveDownload(file.getId());
        String encoded = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(new FileSystemResource(download.path()));
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static LocalDate parseDate(Object value) {
        String text = text(value);
        if (text == null || text.isBlank()) {
            return null;
        }
        return LocalDate.parse(text.trim().substring(0, 10));
    }
}
