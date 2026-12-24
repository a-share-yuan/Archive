package com.fssc.archive.evidence.controller;

import java.io.OutputStream;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.evidence.entity.ArEvidenceDownload;
import com.fssc.archive.evidence.entity.ArEvidencePackage;
import com.fssc.archive.evidence.mapper.ArEvidenceDownloadMapper;
import com.fssc.archive.evidence.mapper.ArEvidencePackageMapper;
import com.fssc.archive.evidence.service.EvidencePackageService;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.security.annotation.RequiresPerm;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

/**
 * 取证包控制器。
 *
 * <p>生成取证包、批量打印下载、下载留痕查询。下载 ZIP 内含受控水印说明（调阅人/时间/用途），
 * 并在 {@code ar_evidence_download} 留下可追溯记录。</p>
 */
@RestController
@RequestMapping("/api/tenant/archive/evidence")
@RequiredArgsConstructor
public class EvidencePackageController {

    private final EvidencePackageService evidenceService;
    private final ArEvidencePackageMapper packageMapper;
    private final ArEvidenceDownloadMapper downloadMapper;

    /**
     * 生成取证包。
     *
     * @param req 请求体：{@code {voucherIds: [...], packageName: "...", keyword: "业务编号"}}；
     *            {@code keyword} 为穿透页输入的原始查询串，有值时按它重放穿透（能带上卷内件附件），
     *            否则退回按凭证 ID 重放
     * @return 取证包记录
     */
    @PostMapping("/generate")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "生成取证包")
    public Result<ArEvidencePackage> generate(@RequestBody GenerateReq req) {
        Long operator = UserContext.get() == null ? null : UserContext.get().getUserId();
        return Result.success(evidenceService.generate(req.voucherIds(), req.packageName(), operator,
                req.keyword()));
    }

    /** 取证包列表 */
    @GetMapping("/list")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArEvidencePackage>> list() {
        return Result.success(packageMapper.selectList(
                new LambdaQueryWrapper<ArEvidencePackage>().orderByDesc(ArEvidencePackage::getId)));
    }

    /**
     * 批量打印/下载取证包（ZIP，可直接送打印机）。
     *
     * <p>{@code purpose} 为本次调阅用途，会写进包内受控水印说明与下载留痕。</p>
     */
    @GetMapping("/print/{packageNo}")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "PRINT", desc = "下载取证包")
    public void print(@PathVariable String packageNo,
                      @RequestParam(required = false) String purpose,
                      HttpServletRequest request,
                      HttpServletResponse response) throws Exception {
        LoginUser user = UserContext.get();
        String operator = user == null ? null : user.getUsername();
        String operatorName = user == null ? null : user.getRealName();
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"" + packageNo + ".zip\"");
        try (OutputStream out = response.getOutputStream()) {
            evidenceService.printPackage(packageNo, out, operator, operatorName, purpose,
                    new EvidencePackageService.DownloadMeta(clientIp(request),
                            request.getHeader("User-Agent")));
        }
    }

    /** 下载留痕列表（按包号可选过滤，倒序）。 */
    @GetMapping("/downloads")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArEvidenceDownload>> downloads(@RequestParam(required = false) String packageNo) {
        return Result.success(ArchiveDatabaseDialect.selectTop(downloadMapper,
                new LambdaQueryWrapper<ArEvidenceDownload>()
                        .eq(packageNo != null && !packageNo.isBlank(),
                                ArEvidenceDownload::getPackageNo, packageNo)
                        .orderByDesc(ArEvidenceDownload::getId),
                200));
    }

    /** 客户端 IP：优先取代理头首段，避免记录成 nginx 回环地址。 */
    private static String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            int comma = xff.indexOf(',');
            return (comma > 0 ? xff.substring(0, comma) : xff).trim();
        }
        String real = request.getHeader("X-Real-IP");
        return real == null || real.isBlank() ? request.getRemoteAddr() : real;
    }

    /**
     * 生成取证包请求体。
     *
     * @param voucherIds  凭证 ID 集合
     * @param packageName 取证包名称
     * @param keyword     穿透页原始查询串（业务编号/凭证号）；有值时按它重放穿透，
     *                    才能取到卷内件附件（按合成负 voucherId 重放会丢卷内件）
     */
    public record GenerateReq(List<Long> voucherIds, String packageName, String keyword) {
    }
}
