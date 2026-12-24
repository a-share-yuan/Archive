package com.fssc.archive.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;

class VoucherDedupServiceTest {

    private final ArStandardVoucherMapper standardMapper = mock(ArStandardVoucherMapper.class);
    private final ArEInvoiceMapper invoiceMapper = mock(ArEInvoiceMapper.class);
    private final VoucherDedupService service = new VoucherDedupService(standardMapper, invoiceMapper);

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void sameTicketUnderAnotherVoucherIsSuspect() {
        when(standardMapper.selectList(any())).thenReturn(List.of(existing(5L, "记-001")));

        var result = service.checkStandard(StandardVoucherKind.DIGITAL_INVOICE, "INV-001", "记-002", null);

        assertTrue(result.suspect());
        assertEquals(5L, result.hitId());
        assertTrue(result.message().contains("记-001"));
        assertTrue(result.message().contains("记-002"));
    }

    @Test
    void idempotentRepushToSameVoucherIsNotSuspect() {
        when(standardMapper.selectList(any())).thenReturn(List.of(existing(5L, "记-001")));

        var result = service.checkStandard(StandardVoucherKind.DIGITAL_INVOICE, "INV-001", "记-001", null);

        assertFalse(result.suspect());
    }

    @Test
    void failedParseRowsNeverParticipateInDedup() {
        var result = service.checkStandard(StandardVoucherKind.DIGITAL_INVOICE, "FAILED-abc", "记-002", null);

        assertFalse(result.suspect());
        verify(standardMapper, never()).selectList(any());
    }

    @Test
    void conflictsAreCollectedForBothTables() {
        ArStandardVoucher suspect = existing(5L, "记-001");
        suspect.setDedupStatus(VoucherDedupService.SUSPECT);
        suspect.setVoucherUniqueNo("INV-001");
        ArEInvoice invoice = new ArEInvoice();
        invoice.setId(9L);
        invoice.setInvoiceNo("2200001");
        invoice.setVoucherNo("记-009");
        invoice.setDedupStatus(VoucherDedupService.SUSPECT);
        when(standardMapper.selectList(any())).thenReturn(List.of(suspect));
        when(invoiceMapper.selectList(any())).thenReturn(List.of(invoice));

        List<String> conflicts = service.findConflicts(Set.of(), Set.of("记-001"));

        assertEquals(2, conflicts.size());
        assertTrue(conflicts.get(0).contains("INV-001"));
        assertTrue(conflicts.get(1).contains("2200001"));
    }

    private static ArStandardVoucher existing(Long id, String voucherNo) {
        ArStandardVoucher row = new ArStandardVoucher();
        row.setId(id);
        row.setVoucherKind("DIGITAL_INVOICE");
        row.setVoucherUniqueNo("INV-001");
        row.setVoucherNo(voucherNo);
        row.setAmount(new BigDecimal("100.00"));
        row.setDedupStatus(VoucherDedupService.NORMAL);
        return row;
    }
}
