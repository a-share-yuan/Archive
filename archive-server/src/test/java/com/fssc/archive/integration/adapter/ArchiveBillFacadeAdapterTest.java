package com.fssc.archive.integration.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.framework.facade.dto.BillArchiveDTO;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;

class ArchiveBillFacadeAdapterTest {

    private AccountingSystemPort accounting;
    private ArchiveBillFacadeAdapter adapter;

    @BeforeEach
    void setUp() {
        TenantContext.set(1L);
        accounting = mock(AccountingSystemPort.class);
        adapter = new ArchiveBillFacadeAdapter(accounting);
        when(accounting.listPendingArchiveBills(eq(1L), isNull(), anyInt())).thenReturn(List.of(
                new AccountingSystemPort.PendingBill(101L, "BX-001", 1L, "2026-10",
                        new BigDecimal("128.00"), "记-001", "差旅报销单"),
                new AccountingSystemPort.PendingBill(102L, "BX-002", 1L, "2026-11",
                        new BigDecimal("256.00"), "记-002", "办公采购单"),
                new AccountingSystemPort.PendingBill(103L, "BX-003", 1L, "2026-11",
                        new BigDecimal("512.00"), "记-003", "会议费用单")));
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void searchesBusinessFieldsBeforePaging() {
        PageResult<BillArchiveDTO> result = adapter.findPendingArchiveBills(1, 1, null, "采购", null);

        assertEquals(1, result.getTotal());
        assertEquals(1, result.getList().size());
        assertEquals("BX-002", result.getList().get(0).getBillNo());
        assertEquals("办公采购单", result.getList().get(0).getTitle());
        verify(accounting).listPendingArchiveBills(1L, null, 500);
    }

    @Test
    void searchesBillNumberCaseInsensitively() {
        PageResult<BillArchiveDTO> result = adapter.findPendingArchiveBills(1, 20, null, "bx-003", null);

        assertEquals(1, result.getTotal());
        assertEquals(103L, result.getList().get(0).getId());
    }

    @Test
    void pagesFilteredResultsWithStableTotal() {
        PageResult<BillArchiveDTO> first = adapter.findPendingArchiveBills(1, 1, null, "BX-00", null);
        PageResult<BillArchiveDTO> second = adapter.findPendingArchiveBills(2, 1, null, "BX-00", null);

        assertEquals(3, first.getTotal());
        assertEquals(3, second.getTotal());
        assertEquals("BX-001", first.getList().get(0).getBillNo());
        assertEquals("BX-002", second.getList().get(0).getBillNo());
        assertEquals(3, first.getPages());
    }

    @Test
    void returnsEmptyPageForUnknownKeyword() {
        PageResult<BillArchiveDTO> result = adapter.findPendingArchiveBills(1, 20, null, "不存在", null);

        assertEquals(0, result.getTotal());
        assertTrue(result.getList().isEmpty());
    }
}
