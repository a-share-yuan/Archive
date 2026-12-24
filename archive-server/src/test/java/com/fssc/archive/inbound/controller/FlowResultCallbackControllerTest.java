package com.fssc.archive.inbound.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.document.service.ArchiveApprovalService;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.facade.ArchiveFacade;
import com.fssc.archive.integration.ArchiveBridgeSigner;

class FlowResultCallbackControllerTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef0123";

    private final ArchiveFacade facade = mock(ArchiveFacade.class);
    /** 归档回调走审批单做幂等（本机已签署则忽略），其余流程仍直落 facade */
    private final ArchiveApprovalService approvalService = mock(ArchiveApprovalService.class);
    private final ArchiveCryptoService crypto = new ArchiveCryptoService("legacy");
    private final FlowResultCallbackController controller = new FlowResultCallbackController(
            facade, approvalService, crypto, new ObjectMapper());

    private MockHttpServletRequest signedRequest(String body, String sigOverride) {
        ReflectionTestUtils.setField(controller, "secret", SECRET);
        long ts = System.currentTimeMillis() / 1000;
        String canonical = ts + ".1|POST|/api/inbound/flow-result." + body;
        String sig = sigOverride != null ? sigOverride
                : crypto.currentSignaturePrefix() + crypto.currentHmacHex(SECRET, canonical);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/inbound/flow-result");
        req.addHeader(ArchiveBridgeSigner.HEADER_TENANT, "1");
        req.addHeader(ArchiveBridgeSigner.HEADER_TIMESTAMP, String.valueOf(ts));
        req.addHeader(ArchiveBridgeSigner.HEADER_SIGNATURE, sig);
        return req;
    }

    @Test
    void validSignedCallbackInvokesArchiveApproval() {
        String body = "{\"bizType\":\"FM_ARCHIVE\",\"bizId\":5,\"approved\":true}";
        ResponseEntity<?> resp = controller.flowResult(body, signedRequest(body, null));

        assertEquals(200, resp.getStatusCode().value());
        // 归档回调经审批单收尾（幂等），不再直接调 facade，避免同一卷被两套入口各定论一次
        verify(approvalService).handleExternalCallback(5L, true, null);
        verify(facade, never()).handleArchiveApproval(5L, true);
    }

    @Test
    void invalidSignatureIsRejectedWithoutHandling() {
        String body = "{\"bizType\":\"FM_ARCHIVE\",\"bizId\":5,\"approved\":true}";
        ResponseEntity<?> resp = controller.flowResult(body,
                signedRequest(body, "sha256=deadbeef"));

        assertEquals(401, resp.getStatusCode().value());
        verify(approvalService, never()).handleExternalCallback(5L, true, null);
    }

    @Test
    void borrowCallbackPassesEndOperator() {
        String body = "{\"bizType\":\"FM_BORROW\",\"bizId\":9,\"approved\":false,\"endOperUserId\":42}";
        ResponseEntity<?> resp = controller.flowResult(body, signedRequest(body, null));

        assertEquals(200, resp.getStatusCode().value());
        verify(facade).handleBorrowApproval(9L, false, 42L);
    }
}
