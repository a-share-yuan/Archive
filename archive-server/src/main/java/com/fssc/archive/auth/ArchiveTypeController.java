package com.fssc.archive.auth;

import com.fssc.archive.auth.entity.SysArchiveType;
import com.fssc.archive.common.core.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/archive-type")
@RequiredArgsConstructor
public class ArchiveTypeController {

    private final ArchiveTypeService service;

    /** 公开接口：列出所有启用的档案类型（前端加载下拉选项用） */
    @GetMapping("/enabled")
    public Result<List<SysArchiveType>> enabled() {
        return Result.success(service.listEnabled());
    }

    /** 管理接口：列出全部（含禁用） */
    @GetMapping("/list")
    public Result<List<SysArchiveType>> list() {
        return Result.success(service.listAll());
    }

    @GetMapping("/{id}")
    public Result<SysArchiveType> detail(@PathVariable Long id) {
        return Result.success(service.getById(id));
    }

    @PostMapping
    public Result<Void> create(@RequestBody SysArchiveType entity) {
        service.create(entity);
        return Result.success();
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @RequestBody SysArchiveType entity) {
        entity.setId(id);
        service.update(entity);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return Result.success();
    }
}