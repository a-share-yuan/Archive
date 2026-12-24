package com.fssc.archive.inbound.controller;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.dto.StandardVoucherInboundRequest;
import com.fssc.archive.inbound.dto.StandardVoucherReceipt;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.service.EInvoiceService;
import com.fssc.archive.inbound.service.ArchiveInboundService;
import com.fssc.archive.inbound.service.InboundSignatureVerifier;
import com.fssc.archive.inbound.service.StandardVoucherService;
import com.fssc.archive.lifecycle.entity.ArInboundChannel;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 数电票 XML 入站归档端点。
 *
 * <p>外部系统（报账/应付/税务）推送全电发票 XML，验签走 HMAC 通道（与提交单推送同构），
 * tenantId 来自通道配置，不读请求头。解析后的结构化要素落 ar_einvoice，供审计机读与凭证穿透。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/inbound")
@RequiredArgsConstructor
public class EInvoiceController {

    private final EInvoiceService service;
    private final StandardVoucherService standardVoucherService;
    private final ArchiveInboundService inboundService;
    private final InboundSignatureVerifier verifier;
    private final ObjectMapper objectMapper;

    /**
     * 推送数电票 XML（HMAC 鉴权，匿名可用）。
     *
     * <p>查询参数 voucherNo 关联凭证号；XML 原文作为 body 参与验签（body hash 入签名）。
     * 文件名用查询参数 sourceFileId 标识来源。</p>
     */
    @PostMapping("/einvoice")
    public ResponseEntity<?> push(@RequestBody String xml,
                                  @RequestParam(required = false) String voucherNo,
                                  @RequestParam(required = false) String sourceFileId,
                                  HttpServletRequest request) {
        String channel = request.getHeader(InboundSignatureVerifier.H_CHANNEL);
        ArInboundChannel ch = inboundService.authenticate(
                channel,
                request.getHeader(InboundSignatureVerifier.H_TIMESTAMP),
                request.getHeader(InboundSignatureVerifier.H_SIGNATURE),
                request.getMethod(), request.getRequestURI(), xml);

        final ArEInvoice[] out = new ArEInvoice[1];
        TenantContext.callAs(ch.getTenantId(),
                () -> out[0] = service.receive(xml, sourceFileId, voucherNo, null, ch.getChannelCode()));
        log.info("[数电票入站] channel={} tenant={} invoiceNo={} status={}",
                channel, ch.getTenantId(), out[0].getInvoiceNo(), out[0].getParseStatus());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", out[0].getId(),
                "invoiceNo", out[0].getInvoiceNo(),
                "parseStatus", out[0].getParseStatus(),
                "parseMessage", out[0].getParseMessage() == null ? "" : out[0].getParseMessage()));
    }

    @PostMapping("/standard-voucher")
    @OperLog(module = "STANDARD_VOUCHER", operType = "INSERT", desc = "接收电子凭证会计数据标准报文")
    public ResponseEntity<Result<StandardVoucherReceipt>> pushStandard(@Validated @RequestBody String rawBody,
                                                                       HttpServletRequest request) {
        ArInboundChannel channel;
        try {
            channel = inboundService.authenticate(
                    request.getHeader(InboundSignatureVerifier.H_CHANNEL),
                    request.getHeader(InboundSignatureVerifier.H_TIMESTAMP),
                    request.getHeader(InboundSignatureVerifier.H_SIGNATURE),
                    request.getMethod(), request.getRequestURI(), rawBody);
        } catch (BizException error) {
            int status = error.getCode() == ErrorCode.UNAUTHORIZED.getCode()
                    ? HttpStatus.UNAUTHORIZED.value() : HttpStatus.BAD_REQUEST.value();
            return ResponseEntity.status(status).body(Result.fail(error));
        }
        try {
            StandardVoucherInboundRequest payload = objectMapper.readValue(rawBody, StandardVoucherInboundRequest.class);
            if (payload == null || payload.kind() == null || payload.kind().isBlank()
                    || payload.contentBase64() == null || payload.contentBase64().isBlank()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "kind 与 contentBase64 不能为空");
            }
            StandardVoucherKind kind = StandardVoucherKind.fromCode(payload.kind());
            byte[] content = Base64.getDecoder().decode(payload.contentBase64());
            String xml = new String(content, StandardCharsets.UTF_8);
            final StandardVoucherReceipt[] receipt = new StandardVoucherReceipt[1];
            TenantContext.callAs(channel.getTenantId(), () -> receipt[0] = standardVoucherService.receive(
                    kind, xml, payload.voucherNo(), payload.sourceFileId(), channel.getChannelCode()));
            log.info("[标准凭证入站] channel={} tenant={} kind={} id={} status={} duplicate={}",
                    channel.getChannelCode(), channel.getTenantId(), kind, receipt[0].id(),
                    receipt[0].parseStatus(), receipt[0].duplicate());
            return ResponseEntity.status(HttpStatus.CREATED).body(Result.success(receipt[0]));
        } catch (IllegalArgumentException error) {
            throw new BizException(ErrorCode.PARAM_INVALID, error.getMessage());
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子凭证入站报文不是合法 JSON");
        }
    }

    @GetMapping("/admin/standard-voucher/page")
    @RequiresPerm("compliance:archive:list")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "QUERY", desc = "查询电子凭证台账")
    public Result<PageResult<ArStandardVoucher>> standardVoucherPage(
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "20") Long pageSize,
            @RequestParam(required = false) String voucherNo,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String parseStatus,
            @RequestParam(required = false) String dedupStatus) {
        return Result.success(standardVoucherService.page(pageNum, pageSize, voucherNo, kind, parseStatus,
                dedupStatus));
    }

    @GetMapping("/admin/standard-voucher/{id}")
    @RequiresPerm("compliance:archive:list")
    @RequiresFeature("FSSC_ARCHIVE")
    @OperLog(module = "STANDARD_VOUCHER", operType = "QUERY", desc = "查看电子凭证明细")
    public Result<ArStandardVoucher> standardVoucherDetail(@PathVariable Long id) {
        return Result.success(standardVoucherService.detail(id));
    }

    @GetMapping("/standard-voucher/by-voucher")
    @RequiresPerm("compliance:archive:list")
    @RequiresFeature("FSSC_ARCHIVE")
    public Result<List<ArStandardVoucher>> standardVoucherByVoucher(
            @RequestParam(required = false) String voucherNo,
            @RequestParam(required = false) Long voucherId) {
        return Result.success(standardVoucherService.listByVoucher(voucherNo, voucherId));
    }

    /** 管理端：数电票台账分页（需登录 + 权限）。 */
    @GetMapping("/admin/einvoice/page")
    @RequiresPerm("compliance:archive:list")
    public PageResult<ArEInvoice> page(@RequestParam(defaultValue = "1") Long pageNum,
                                       @RequestParam(defaultValue = "20") Long pageSize,
                                       @RequestParam(required = false) String voucherNo,
                                       @RequestParam(required = false) String invoiceNo) {
        return service.page(pageNum, pageSize, voucherNo, invoiceNo);
    }

    /** 管理端：单张数电票明细（含原始XML，需登录 + 权限）。 */
    @GetMapping("/admin/einvoice/{id}")
    @RequiresPerm("compliance:archive:list")
    public ArEInvoice detail(@PathVariable Long id) {
        return service.detail(id);
    }

    /** 凭证穿透展示用：按凭证号取数电票要素精简视图。 */
    @GetMapping("/einvoice/by-voucher")
    @RequiresPerm("compliance:archive:list")
    public Result<List<Map<String, Object>>> byVoucher(@RequestParam String voucherNo) {
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (ArEInvoice e : service.listByVoucherNo(voucherNo)) {
            out.add(service.briefView(e.getId()));
        }
        return Result.success(out);
    }
}
