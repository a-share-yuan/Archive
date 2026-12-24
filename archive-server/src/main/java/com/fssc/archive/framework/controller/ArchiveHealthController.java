package com.fssc.archive.framework.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;

import lombok.extern.slf4j.Slf4j;

/**
 * 健康检查控制器（免鉴权）。
 *
 * <p>供 K8s / SLB / 监控系统探活。路径在认证过滤器白名单内。
 */
@Slf4j
@RestController
@RequestMapping("/api/health")
public class ArchiveHealthController {

    /**
     * 探活。
     *
     * @return UP
     */
    @GetMapping
    public Result<String> health() {
        return Result.success("UP");
    }
}
