package com.fssc.archive.inbound.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.dto.InboundSubmissionRequest;
import com.fssc.archive.inbound.service.ArchiveInboundService;
import com.fssc.archive.inbound.service.InboundSignatureVerifier;
import com.fssc.archive.lifecycle.entity.ArInboundChannel;
import com.fssc.archive.lifecycle.entity.ArSubmission;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 外部业务系统入站推送端点（收集阶段入站半边）。
 *
 * <p>与 FSSC 侧 {@code /api/archive-bridge/**}（出站拉取）对称，共同构成档案收集层。
 * 鉴权走 HMAC 签名，不走 JWT 登录态；租户来自通道配置，绝不读请求头。
 */
@Slf4j
@RestController
@RequestMapping("/api/inbound")
@RequiredArgsConstructor
public class ArchiveInboundController {

    private final ArchiveInboundService inboundService;
    private final InboundSignatureVerifier verifier;
    private final ObjectMapper objectMapper;

    /** 推送提交单（HMAC 鉴权，匿名可用）。 */
    @PostMapping("/submission")
    public ResponseEntity<?> push(@RequestBody String rawBody, HttpServletRequest request) {
        return doPush(rawBody, request);
    }

    /** 幂等重推：同 externalKey 覆盖未归档提交单。 */
    @PutMapping("/submission/{externalKey}")
    public ResponseEntity<?> repush(@PathVariable String externalKey,
                                    @RequestBody String rawBody, HttpServletRequest request) {
        return doPush(rawBody, request);
    }

    private ResponseEntity<?> doPush(String rawBody, HttpServletRequest request) {
        String channel = request.getHeader(InboundSignatureVerifier.H_CHANNEL);
        ArInboundChannel ch = inboundService.authenticate(
                channel,
                request.getHeader(InboundSignatureVerifier.H_TIMESTAMP),
                request.getHeader(InboundSignatureVerifier.H_SIGNATURE),
                request.getMethod(), request.getRequestURI(), rawBody);

        InboundSubmissionRequest dto;
        try {
            dto = objectMapper.readValue(rawBody, InboundSubmissionRequest.class);
        } catch (IOException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不是合法JSON：" + e.getMessage());
        }

        final Long[] id = new Long[1];
        TenantContext.callAs(ch.getTenantId(), () -> id[0] = inboundService.receive(ch, dto));
        log.info("[入站推送] 受理 channel={} tenant={} submission={}",
                channel, ch.getTenantId(), id[0]);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("submissionId", id[0], "status", "RECEIVED"));
    }

    /** 回执查询（HMAC 鉴权）。 */
    @GetMapping("/submission/{externalKey}/receipt")
    public Map<String, Object> receipt(@PathVariable String externalKey,
                                       @RequestHeader(InboundSignatureVerifier.H_CHANNEL) String channel,
                                       @RequestHeader(InboundSignatureVerifier.H_TIMESTAMP) String ts,
                                       @RequestHeader(InboundSignatureVerifier.H_SIGNATURE) String sig,
                                       HttpServletRequest request) {
        // authenticate 内部完成验签与通道存在性校验，并携带通道自身的 maxSkew
        ArInboundChannel ch = inboundService.authenticate(channel, ts, sig,
                request.getMethod(), request.getRequestURI(), "");
        final Map<String, Object>[] out = new Map[1];
        TenantContext.callAs(ch.getTenantId(),
                () -> out[0] = inboundService.receipt(channel, externalKey));
        return out[0];
    }

    /** 内部管理：分页查看推送记录（需登录 + 权限）。路径避开入站白名单通配。 */
    @GetMapping("/admin/submission/page")
    @RequiresPerm("compliance:archive:list")
    public PageResult<ArSubmission> page(@RequestParam(defaultValue = "1") Long pageNum,
                                         @RequestParam(defaultValue = "20") Long pageSize,
                                         @RequestParam(required = false) String status) {
        return inboundService.page(pageNum, pageSize, status);
    }

    /** 联调自测：按给定通道生成签名（仅本机/内网开放，返回不含密钥）。 */
    @PostMapping("/sign-test")
    @RequiresPerm("compliance:archive:create")
    public Map<String, Object> signTest(@RequestBody Map<String, String> body) {
        String channel = body.get("channelCode");
        String secretPlain = body.get("secret");
        long ts = body.get("ts") == null
                ? System.currentTimeMillis() / 1000 : Long.parseLong(body.get("ts"));
        String method = body.getOrDefault("method", "POST");
        String path = body.getOrDefault("path", "/api/inbound/submission");
        String payload = body.getOrDefault("body", "");
        return Map.of(
                "channel", channel,
                "ts", ts,
                "signature", verifier.sign(secretPlain, ts, channel, method, path, payload));
    }

}
