package com.fssc.archive.security.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.security.entity.ArSecurityLevelChange;
import com.fssc.archive.security.service.ArchiveSecurityLevelService;

import lombok.RequiredArgsConstructor;

/** 密级管理端点。 */
@RestController
@RequestMapping("/api/tenant/archive/security-level")
@RequiredArgsConstructor
public class ArchiveSecurityLevelController {

    private final ArchiveSecurityLevelService securityLevelService;

    /** 密级字典。 */
    @GetMapping("/levels")
    @RequiresPerm("compliance:archive:list")
    public Result<List<Map<String, Object>>> levels() {
        return Result.success(securityLevelService.dictionary());
    }

    /** 调整档案密级。 */
    @PostMapping("/archives/{id}")
    @RequiresPerm("compliance:archive:security")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "调整档案密级")
    public Result<Void> updateArchive(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        securityLevelService.updateArchiveLevel(id,
                body.get("level") == null ? null : String.valueOf(body.get("level")),
                body.get("reason") == null ? null : String.valueOf(body.get("reason")));
        return Result.success();
    }

    /** 档案密级变更历史。 */
    @GetMapping("/archives/{id}/changes")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArSecurityLevelChange>> changes(@PathVariable Long id) {
        return Result.success(securityLevelService.changes(id));
    }

    /** 调整用户密级。 */
    @PutMapping("/users/{id}")
    @RequiresPerm("sys:user:update")
    @OperLog(module = "SYSTEM", operType = "UPDATE", desc = "调整用户密级")
    public Result<Void> updateUser(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        securityLevelService.updateUserLevel(id,
                body.get("level") == null ? null : String.valueOf(body.get("level")));
        return Result.success();
    }
}
