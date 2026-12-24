package com.fssc.archive.sys;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.framework.log.ArchiveAuditService;
import com.fssc.archive.framework.log.ArAuditLogChain;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.security.annotation.RequiresRole;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/tenant/sys/operation-log")
@RequiredArgsConstructor
public class ArchiveAuditController {
    private final ArchiveAuditService service;

    @GetMapping("/page")
    @RequiresPerm("sys:audit:list")
    @RequiresRole("SECURITY_AUDITOR")
    public Result<IPage<ArAuditLogChain>> page(@RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "20") int size,
                                               @RequestParam(required = false) String username,
                                               @RequestParam(required = false) String module,
                                               @RequestParam(required = false) String result) {
        return Result.success(service.page(page, size, username, module, result));
    }

    @PostMapping("/verify")
    @RequiresPerm("sys:audit:verify")
    @RequiresRole("SECURITY_AUDITOR")
    public Result<Map<String, Object>> verify() {
        return Result.success(service.verify());
    }
}
