package com.fssc.archive.todo.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.todo.service.ArchiveNoticeService;
import com.fssc.archive.todo.service.GlobalSearchService;
import com.fssc.archive.todo.service.TodoService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/tenant/archive")
@RequiredArgsConstructor
public class ArchiveTodoController {

    private final TodoService todoService;
    private final GlobalSearchService globalSearchService;
    private final ArchiveNoticeService noticeService;

    @GetMapping("/todo")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "查询我的待办")
    public Result<Map<String, Object>> todo(@RequestParam(defaultValue = "5") int limit) {
        return Result.success(todoService.overview(limit));
    }

    @GetMapping("/notices")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "查询我的站内信")
    public Result<Map<String, Object>> notices(@RequestParam(defaultValue = "10") int limit) {
        return Result.success(noticeService.list(limit));
    }

    @PostMapping("/notices/{id}/read")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "标记站内信已读")
    public Result<Void> readNotice(@PathVariable Long id) {
        noticeService.markRead(id);
        return Result.success();
    }

    @PostMapping("/notices/read-all")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "全部站内信标为已读")
    public Result<Void> readAllNotices() {
        noticeService.markAllRead();
        return Result.success();
    }

    @GetMapping("/global/search")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "全局搜索")
    public Result<Map<String, Object>> search(@RequestParam String keyword,
                                              @RequestParam(defaultValue = "8") int limit) {
        return Result.success(globalSearchService.search(keyword, limit));
    }
}
