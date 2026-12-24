package com.fssc.archive.inbound.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.exception.ArchiveExceptionHandler;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.dto.StandardVoucherReceipt;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.service.ArchiveInboundService;
import com.fssc.archive.inbound.service.EInvoiceService;
import com.fssc.archive.inbound.service.InboundSignatureVerifier;
import com.fssc.archive.inbound.service.StandardVoucherService;
import com.fssc.archive.lifecycle.entity.ArInboundChannel;

class EInvoiceControllerTest {

    private static final String CHANNEL_HEADER = InboundSignatureVerifier.H_CHANNEL;
    private static final String TS_HEADER = InboundSignatureVerifier.H_TIMESTAMP;
    private static final String SIGNATURE_HEADER = InboundSignatureVerifier.H_SIGNATURE;

    private final ArchiveInboundService inbound = mock(ArchiveInboundService.class);
    private final EInvoiceService invoices = mock(EInvoiceService.class);
    private final StandardVoucherService vouchers = mock(StandardVoucherService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        EInvoiceController controller = new EInvoiceController(invoices, vouchers,
                inbound, new InboundSignatureVerifier(new ArchiveCryptoService("legacy")), objectMapper);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ArchiveExceptionHandler())
                .build();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void validSignedPayloadReturnsCreatedAndUsesChannelTenant() throws Exception {
        ArInboundChannel channel = new ArInboundChannel();
        channel.setChannelCode("CH1");
        channel.setTenantId(7L);
        when(inbound.authenticate(eq("CH1"), eq("1"), eq("sig"), eq("POST"),
                eq("/api/inbound/standard-voucher"), anyString())).thenReturn(channel);
        AtomicLong observedTenant = new AtomicLong();
        doAnswer(invocation -> {
            observedTenant.set(TenantContext.getTenantId());
            return new StandardVoucherReceipt(11L, "DIGITAL_INVOICE", "INV-001", "记-001",
                    99L, "PARSED", null, false);
        }).when(vouchers).receive(eq(StandardVoucherKind.DIGITAL_INVOICE), anyString(),
                eq("记-001"), eq("F1"), eq("CH1"));

        mvc.perform(post("/api/inbound/standard-voucher")
                        .header(CHANNEL_HEADER, "CH1")
                        .header(TS_HEADER, "1")
                        .header(SIGNATURE_HEADER, "sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("DIGITAL_INVOICE")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(11))
                .andExpect(jsonPath("$.data.parseStatus").value("PARSED"))
                .andExpect(jsonPath("$.data.duplicate").value(false));

        assertEquals(7L, observedTenant.get());
        verify(vouchers).receive(StandardVoucherKind.DIGITAL_INVOICE, "<xbrli:xbrl/>",
                "记-001", "F1", "CH1");
    }

    @Test
    void wrongKeyReturnsUnauthorizedBeforeParsing() throws Exception {
        when(inbound.authenticate(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new BizException(ErrorCode.UNAUTHORIZED, "签名错误"));

        mvc.perform(post("/api/inbound/standard-voucher")
                        .header(CHANNEL_HEADER, "CH1")
                        .header(TS_HEADER, "1")
                        .header(SIGNATURE_HEADER, "wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("DIGITAL_INVOICE")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        verify(vouchers, never()).receive(any(), anyString(), any(), any(), any());
    }

    @Test
    void expiredTimestampReturnsBadRequest() throws Exception {
        when(inbound.authenticate(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new BizException(ErrorCode.PARAM_INVALID, "timestamp out of window"));

        mvc.perform(post("/api/inbound/standard-voucher")
                        .header(CHANNEL_HEADER, "CH1")
                        .header(TS_HEADER, "1")
                        .header(SIGNATURE_HEADER, "sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("DIGITAL_INVOICE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()));

        verify(vouchers, never()).receive(any(), anyString(), any(), any(), any());
    }

    @Test
    void malformedJsonReturnsBusinessFailure() throws Exception {
        ArInboundChannel channel = new ArInboundChannel();
        channel.setChannelCode("CH1");
        channel.setTenantId(7L);
        when(inbound.authenticate(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(channel);

        mvc.perform(post("/api/inbound/standard-voucher")
                        .header(CHANNEL_HEADER, "CH1")
                        .header(TS_HEADER, "1")
                        .header(SIGNATURE_HEADER, "sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()));

        verify(vouchers, never()).receive(any(), anyString(), any(), any(), any());
    }

    @Test
    void invalidBase64IsNotPersisted() throws Exception {
        ArInboundChannel channel = new ArInboundChannel();
        channel.setChannelCode("CH1");
        channel.setTenantId(7L);
        when(inbound.authenticate(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(channel);
        String body = "{\"kind\":\"DIGITAL_INVOICE\",\"contentBase64\":\"%%%\"}";

        mvc.perform(post("/api/inbound/standard-voucher")
                        .header(CHANNEL_HEADER, "CH1")
                        .header(TS_HEADER, "1")
                        .header(SIGNATURE_HEADER, "sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()));

        verify(vouchers, never()).receive(any(), anyString(), any(), any(), any());
    }

    @Test
    void invoiceByVoucherUsesUnifiedResponseEnvelope() throws Exception {
        ArEInvoice invoice = new ArEInvoice();
        invoice.setId(1L);
        when(invoices.listByVoucherNo("记-001")).thenReturn(List.of(invoice));
        when(invoices.briefView(1L)).thenReturn(Map.of("invoiceNo", "INV-001", "voucherNo", "记-001"));

        mvc.perform(get("/api/inbound/einvoice/by-voucher").param("voucherNo", "记-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].invoiceNo").value("INV-001"))
                .andExpect(jsonPath("$.data[0].voucherNo").value("记-001"));
    }

    private static String body(String kind) {
        String xml = Base64.getEncoder().encodeToString("<xbrli:xbrl/>".getBytes(StandardCharsets.UTF_8));
        return "{\"kind\":\"" + kind + "\",\"voucherNo\":\"记-001\","
                + "\"sourceFileId\":\"F1\",\"contentBase64\":\"" + xml + "\"}";
    }
}
