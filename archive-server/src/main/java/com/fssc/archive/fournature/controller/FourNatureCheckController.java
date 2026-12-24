package com.fssc.archive.fournature.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.fournature.entity.ArFourNatureCheck;
import com.fssc.archive.fournature.service.FourNatureCheckService;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;

import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

/**
 * 四性检测控制器。
 *
 * <p>提供按卷执行检测、查看最近结论、历史分页与报告下载。
 * 检测结论同时作为归档门禁的判据（见 {@code ArchiveService#archive}）。</p>
 */
@RestController
@RequestMapping("/api/tenant/archive/four-nature")
@RequiredArgsConstructor
public class FourNatureCheckController {

    private final FourNatureCheckService checkService;

    /**
     * 执行四性检测（手工触发）。
     *
     * <p>检测会落库检测结论并影响归档门禁，属写动作，故用 {@code compliance:archive:create}；
     * 查询结论、历史与报告仍沿用只读的 {@code compliance:archive:list}。</p>
     */
    @PostMapping("/check/{archiveId}")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "FOUR_NATURE_CHECK", operType = "OTHER", desc = "执行档案四性检测")
    public com.fssc.archive.common.core.Result<ArFourNatureCheck> check(
            @PathVariable Long archiveId,
            @RequestParam(required = false, defaultValue = "MANUAL") String trigger) {
        return com.fssc.archive.common.core.Result.success(checkService.check(archiveId, trigger, null));
    }

    /** 某卷最近一次检测结论。 */
    @GetMapping("/latest/{archiveId}")
    @RequiresPerm("compliance:archive:list")
    public com.fssc.archive.common.core.Result<ArFourNatureCheck> latest(@PathVariable Long archiveId) {
        return com.fssc.archive.common.core.Result.success(checkService.latest(archiveId));
    }

    /** 检测历史分页。 */
    @GetMapping("/page")
    @RequiresPerm("compliance:archive:list")
    public Result<PageResult<ArFourNatureCheck>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) Long archiveId,
            @RequestParam(required = false) String overallStatus,
            @RequestParam(required = false) String triggerSource) {
        Page<ArFourNatureCheck> page = checkService.page(pageNum, pageSize, archiveId, overallStatus, triggerSource);
        return Result.success(PageResult.of(page.getRecords(), page.getTotal(), pageNum, pageSize));
    }

    /** 下载检测报告（HTML，可直接打印或转 PDF 归档）。 */
    @GetMapping("/report/{checkId}")
    @RequiresPerm("compliance:archive:list")
    public void report(@PathVariable Long checkId, HttpServletResponse response) throws IOException {
        String html = checkService.readReport(checkId);
        if (html == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":404,\"msg\":\"检测报告不存在\",\"success\":false}");
            return;
        }
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/html;charset=UTF-8");
        response.setHeader("Content-Disposition",
                "inline; filename=\"four-nature-" + checkId + ".html\"");
        response.getOutputStream().write(html.getBytes(StandardCharsets.UTF_8));
        response.flushBuffer();
    }
}
