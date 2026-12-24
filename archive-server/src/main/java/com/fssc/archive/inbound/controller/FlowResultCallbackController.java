package com.fssc.archive.inbound.controller;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.document.service.ArchiveApprovalService;
import com.fssc.archive.framework.facade.ArchiveFacade;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.ArchiveBridgeSigner;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 会计系统流程终审结果回调（FSSC → 独立档案系统）。
 *
 * <p><b>为什么需要这个端点</b>：独立部署时 FM_ARCHIVE / FM_BORROW / FM_DESTROY 流程跑在 FSSC，
 * 流程结束不会自动落到本系统。FSSC 的流程收尾动作（{@code ArchiveBizAction}）在完成自身收尾后，
 * 把结论 POST 到本端点，由本系统执行
 * {@link ArchiveFacade#handleArchiveApproval} / {@code handleBorrowApproval} / {@code handleDestroyApproval}，
 * 真正把 archive_status / approvalStatus / 生命周期轴改写。</p>
 *
 * <p><b>鉴权</b>：复用 archive-bridge 共享密钥（{@code archive.integration.secret}）做 HMAC 验签，
 * 签名口径与 {@code /api/archive-bridge/**} 对称（{@link ArchiveBridgeSigner}）：
 * {@code 签名原文 = <ts>.<tenantId>|<METHOD>|<path>.<body>}；请求头
 * {@code X-Archive-Tenant / X-Archive-Timestamp / X-Archive-Signature}。时间窗 300 秒。
 * 未注入密钥时以 503 fail-closed 拒绝。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/inbound")
@RequiredArgsConstructor
public class FlowResultCallbackController {

    /** 回调路径（参与签名原文，必须与 FSSC 侧发送时使用的 path 逐字一致）。 */
    public static final String CALLBACK_PATH = "/api/inbound/flow-result";

    private static final long MAX_SKEW_SECONDS = 300;

    private final ArchiveFacade archiveFacade;
    /**
     * 归档审批回调要过审批单做幂等：本机已签署的轮次，外部回调按重复回调忽略，
     * 不允许同一卷被两套入口各定论一次。
     */
    private final ArchiveApprovalService archiveApprovalService;
    private final ArchiveCryptoService crypto;
    private final ObjectMapper objectMapper;

    @Value("${archive.integration.secret:}")
    private String secret;

    @PostMapping("/flow-result")
    public ResponseEntity<?> flowResult(@RequestBody String rawBody, HttpServletRequest request) {
        // 0) 密钥缺失：fail-closed，不落任何业务表
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "flow callback secret not configured"));
        }
        String tenantHeader = request.getHeader(ArchiveBridgeSigner.HEADER_TENANT);
        String tsHeader = request.getHeader(ArchiveBridgeSigner.HEADER_TIMESTAMP);
        String sigHeader = request.getHeader(ArchiveBridgeSigner.HEADER_SIGNATURE);
        if (tenantHeader == null || tsHeader == null || sigHeader == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "missing signature headers"));
        }
        long ts;
        try {
            ts = Long.parseLong(tsHeader.trim());
        } catch (NumberFormatException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "invalid timestamp"));
        }
        if (Math.abs(System.currentTimeMillis() / 1000 - ts) > MAX_SKEW_SECONDS) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "timestamp out of window"));
        }
        Long tenantId;
        try {
            tenantId = Long.valueOf(tenantHeader.trim());
        } catch (NumberFormatException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "invalid tenant"));
        }
        // 与 ArchiveBridgeSigner 完全一致的签名原文：ts + "." + tenantId + "|METHOD|path" + "." + body
        String canonical = ts + "." + tenantId + "|POST|" + CALLBACK_PATH + "."
                + (rawBody == null ? "" : rawBody);
        if (!crypto.verifyHmac(secret, canonical, sigHeader.trim())) {
            log.warn("[流程回调] 验签失败 tenant={} ip={}", tenantId, request.getRemoteAddr());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "invalid signature"));
        }

        JsonNode node;
        try {
            node = objectMapper.readTree(rawBody);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "invalid json"));
        }
        String bizType = node.path("bizType").asText("");
        if (!node.hasNonNull("bizId")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "missing bizId"));
        }
        long bizId = node.get("bizId").asLong();
        boolean approved = node.path("approved").asBoolean(false);
        Long endOperUserId = node.hasNonNull("endOperUserId") ? node.get("endOperUserId").asLong() : null;

        try {
            TenantContext.callAs(tenantId, () -> {
                switch (bizType) {
                    case "FM_ARCHIVE" -> archiveApprovalService.handleExternalCallback(bizId, approved, endOperUserId);
                    case "FM_BORROW" -> archiveFacade.handleBorrowApproval(bizId, approved, endOperUserId);
                    case "FM_DESTROY" -> archiveFacade.handleDestroyApproval(bizId, approved);
                    default -> throw new IllegalArgumentException("未知流程类型: " + bizType);
                }
            });
        } catch (Exception e) {
            log.error("[流程回调] 处理失败 bizType={} bizId={} approved={}: {}", bizType, bizId, approved, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "handle failed"));
        }
        log.info("[流程回调] 已收尾 bizType={} bizId={} approved={} tenant={}", bizType, bizId, approved, tenantId);
        return ResponseEntity.ok(Map.of("ok", true));
    }
}
