package com.fssc.archive.rule.controller;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.rule.entity.ArArchiveRule;
import com.fssc.archive.rule.service.ArchiveRuleService;

import lombok.RequiredArgsConstructor;

/**
 * 归档规则控制器。
 *
 * <p>权限码 {@code compliance:archive:create} / {@code compliance:archive:list}。
 */
@RestController
@RequestMapping("/api/tenant/archive/rule")
@RequiredArgsConstructor
public class ArchiveRuleController {

    private final ArchiveRuleService ruleService;

    /** 规则列表 */
    @GetMapping("/list")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArArchiveRule>> list(@RequestParam(required = false) String bizType) {
        return Result.success(ruleService.list(bizType));
    }

    /** 取某业务类型生效规则 */
    @GetMapping("/resolve")
    @RequiresPerm("compliance:archive:list")
    public Result<ArArchiveRule> resolve(@RequestParam String bizType) {
        return Result.success(ruleService.resolve(bizType));
    }

    /** 取保管年限（带管理办法默认值兜底） */
    @GetMapping("/retention-years")
    @RequiresPerm("compliance:archive:list")
    public Result<Integer> retentionYears(@RequestParam String bizType) {
        return Result.success(ruleService.retentionYearsOf(bizType));
    }

    /** 新增规则 */
    @PostMapping
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "新增归档规则")
    public Result<Long> create(@RequestBody ArArchiveRule rule) {
        return Result.success(ruleService.create(rule));
    }

    /** 更新规则 */
    @PutMapping
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "更新归档规则")
    public Result<Void> update(@RequestBody ArArchiveRule rule) {
        ruleService.update(rule);
        return Result.success();
    }

    /** 删除规则 */
    @DeleteMapping("/{id}")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "删除归档规则")
    public Result<Void> delete(@PathVariable Long id) {
        ruleService.delete(id);
        return Result.success();
    }
}
