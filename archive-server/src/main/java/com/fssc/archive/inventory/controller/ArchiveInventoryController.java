package com.fssc.archive.inventory.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
import com.fssc.archive.inventory.entity.ArInventoryItem;
import com.fssc.archive.inventory.entity.ArInventoryTask;
import com.fssc.archive.inventory.service.ArchiveInventoryService;

import lombok.RequiredArgsConstructor;

/** 档案盘点端点。 */
@RestController
@RequestMapping("/api/tenant/archive/inventory")
@RequiredArgsConstructor
public class ArchiveInventoryController {

    private final ArchiveInventoryService inventoryService;

    @PostMapping("/tasks")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "创建档案盘点任务")
    public Result<ArInventoryTask> create(@RequestBody Map<String, Object> body) {
        String scopeType = body.get("scopeType") == null ? null : String.valueOf(body.get("scopeType"));
        Long scopeId = body.get("scopeId") == null ? null : Long.valueOf(body.get("scopeId").toString());
        return Result.success(inventoryService.create(scopeType, scopeId,
                body.get("remark") == null ? null : String.valueOf(body.get("remark"))));
    }

    @GetMapping("/tasks/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArInventoryTask>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String status) {
        return Result.success(inventoryService.page(pageNum, pageSize, status));
    }

    @GetMapping("/tasks/{id}")
    @RequiresPerm("compliance:archive:list")
    public Result<ArInventoryTask> detail(@PathVariable Long id) {
        return Result.success(inventoryService.detail(id));
    }

    @GetMapping("/tasks/{id}/items")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArInventoryItem>> items(
            @PathVariable Long id,
            @RequestParam(required = false) String result,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        return Result.success(inventoryService.items(id, result, pageNum, pageSize));
    }

    @PostMapping("/tasks/{id}/scan")
    @RequiresPerm("compliance:archive:create")
    public Result<Map<String, Object>> scan(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return Result.success(inventoryService.scan(id,
                body.get("code") == null ? null : String.valueOf(body.get("code"))));
    }

    @PostMapping("/tasks/{id}/finish")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "结束档案盘点任务")
    public Result<ArInventoryTask> finish(@PathVariable Long id) {
        return Result.success(inventoryService.finish(id));
    }

    @PostMapping("/tasks/{id}/cancel")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "取消档案盘点任务")
    public Result<Void> cancel(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        inventoryService.cancel(id, body.get("reason") == null ? null : String.valueOf(body.get("reason")));
        return Result.success();
    }

    @GetMapping("/tasks/{id}/export")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "导出盘点结果")
    public ResponseEntity<byte[]> export(@PathVariable Long id) {
        byte[] bytes = inventoryService.exportCsv(id);
        String name = URLEncoder.encode("盘点结果-" + id + ".csv", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }
}
