package com.fssc.archive.file.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.document.service.ArchiveLocalFileService;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 文件取流控制器。
 *
 * <p><b>取流分两条腿</b>：
 * <ul>
 *   <li><b>主腿</b>：向会计系统申请一次性下载令牌，再由前端直连会计系统的
 *       {@code /system/file/download?token=} 取流。文件本体始终在会计系统侧，
 *       档案系统不复制文件——这是"独立部署但不做数据搬运"的必然选择。</li>
 *   <li><b>兜底腿</b>：本控制器代理取流（档案系统发起，前端只跟档案系统打交道），
 *       供会计系统不允许前端直连的场景使用。</li>
 * </ul>
 *
 * <p>令牌即身份，因此本端点在认证过滤器白名单内（见 {@code ArchiveJwtAuthFilter}）。
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/tenant/archive/file")
public class ArchiveFileController {

    private final ArchiveLocalFileService localFileService;
    private final AccountingSystemPort accounting;

    /** 会计系统文件下载端点（代理取流用）。 */
    @Value("${archive.integration.file-download-base:http://127.0.0.1:8089}")
    private String fileDownloadBase;

    /**
     * 按文件 ID 取流（凭证穿透附件预览用）。
     *
     * <p>与一次性令牌代理不同，本端点按“本地件优先、会计系统兜底”的顺序取本体：
     * <ul>
     *   <li>{@code source=local}：只认本系统上传件（archive_attachment）；</li>
     *   <li>{@code source=accounting}：只走录入侧契约层，由服务端取字节后回吐；</li>
     *   <li>不传 source：先本地、再会计系统。</li>
     * </ul>
     * 两条腿都取不到时返回 404，避免把“文件缺失”伪装成 500 或空文件。
     *
     * @param fileId 文件 ID
     * @param source 取件来源（local / accounting / 空）
     * @return 文件流
     */
    @GetMapping("/content/{fileId}")
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "QUERY", desc = "凭证穿透附件取流")
    public ResponseEntity<Resource> content(@PathVariable Long fileId,
                                            @RequestParam(required = false) String source) {
        boolean localOnly = "local".equalsIgnoreCase(source);
        boolean accountingOnly = "accounting".equalsIgnoreCase(source);
        if (!accountingOnly) {
            ArchiveLocalFileService.LocalFileDownload local = localFileService.resolveAnyLocalDownload(fileId);
            if (local != null) {
                return inline(local.resource(), local.contentType(), local.fileName());
            }
        }
        if (!localOnly) {
            AccountingSystemPort.FileBytes bytes = accounting.downloadFile(TenantContext.getTenantId(), fileId);
            if (bytes != null && bytes.content() != null && bytes.content().length > 0) {
                return inline(new ByteArrayResource(bytes.content()), bytes.contentType(), bytes.fileName());
            }
        }
        log.warn("附件取流失败：本系统与会计系统均无文件（fileId={}, source={}）", fileId, source);
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(new MediaType(MediaType.TEXT_PLAIN, java.nio.charset.StandardCharsets.UTF_8))
                .body(new ByteArrayResource("附件不可用：本系统与会计系统均未取到该文件"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** 以内联方式回吐文件流（预览不触发下载）。 */
    private static ResponseEntity<Resource> inline(Resource resource, String contentType, String fileName) {
        String type = contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType;
        String name = fileName == null || fileName.isBlank() ? "attachment" : fileName;
        String encoded = java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(type))
                .body(resource);
    }

    /**
     * 代理取流：把会计系统的文件流转发给前端。
     *
     * <p>令牌由会计系统签发，本端点只做转发，不解析令牌内容——
     * 文件本体与访问控制都在会计系统侧闭环。
     *
     * @param token 会计系统签发的一次性下载令牌
     * @param response HTTP 响应
     */
    @GetMapping("/download")
    public void download(@RequestParam String token, HttpServletResponse response) {
        if (token == null || token.isBlank()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        String url = fileDownloadBase + "/api/tenant/system/file/download?token=" + token;
        try {
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
            java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .GET()
                    .timeout(java.time.Duration.ofSeconds(30))
                    .build();
            java.net.http.HttpResponse<byte[]> resp = client.send(req,
                    java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() != 200) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                log.warn("文件取流失败：会计系统返回 {}（token={}）", resp.statusCode(), mask(token));
                return;
            }
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition", "inline");
            try (OutputStream out = response.getOutputStream()) {
                out.write(resp.body());
            }
        } catch (Exception ex) {
            log.error("文件代理取流异常: {}", ex.getMessage(), ex);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 健康检查（免鉴权）。
     *
     * @return 服务状态
     */
    /** 令牌脱敏（只留前 6 位）。 */
    private static String mask(String token) {
        if (token == null || token.length() <= 6) {
            return "***";
        }
        return token.substring(0, 6) + "***";
    }
}
