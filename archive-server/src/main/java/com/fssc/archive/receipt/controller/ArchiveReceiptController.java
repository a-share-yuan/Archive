package com.fssc.archive.receipt.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.receipt.entity.ArArchiveReceipt;
import com.fssc.archive.receipt.service.ArchiveReceiptService;

import lombok.RequiredArgsConstructor;

/** 档案接收移交清单端点。 */
@RestController
@RequestMapping("/api/tenant/archive/receipts")
@RequiredArgsConstructor
public class ArchiveReceiptController {

    private final ArchiveReceiptService receiptService;

    @PostMapping
    @RequiresPerm("compliance:archive:receipt:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "创建接收清单")
    public Result<ArArchiveReceipt> create(@RequestBody Map<String, Object> body) {
        return Result.success(receiptService.create(body));
    }

    @PutMapping("/{id}")
    @RequiresPerm("compliance:archive:receipt:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "编辑接收清单")
    public Result<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        receiptService.update(id, body);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @RequiresPerm("compliance:archive:receipt:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "删除接收清单")
    public Result<Void> delete(@PathVariable Long id) {
        receiptService.delete(id);
        return Result.success();
    }

    @GetMapping("/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArArchiveReceipt>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String keyword) {
        return Result.success(receiptService.page(pageNum, pageSize, status,
                parseDate(from), parseDate(to), keyword));
    }

    @GetMapping("/{id}")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(receiptService.detail(id));
    }

    @PostMapping("/{id}/confirm")
    @RequiresPerm("compliance:archive:receipt:confirm")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "确认接收清单")
    public Result<ArArchiveReceipt> confirm(@PathVariable Long id) {
        return Result.success(receiptService.confirm(id));
    }

    @GetMapping("/{id}/pdf")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "导出接收清单PDF")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        byte[] bytes = receiptService.pdf(id);
        String name = URLEncoder.encode("档案接收移交清单-" + id + ".pdf", StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }

    private static LocalDate parseDate(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value.substring(0, 10));
    }
}
