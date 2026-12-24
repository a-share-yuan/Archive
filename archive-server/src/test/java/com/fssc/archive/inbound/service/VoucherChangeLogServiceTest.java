package com.fssc.archive.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.entity.ArVoucherChangeLog;
import com.fssc.archive.inbound.mapper.ArVoucherChangeLogMapper;

class VoucherChangeLogServiceTest {

    private final ArVoucherChangeLogMapper mapper = Mockito.mock(ArVoucherChangeLogMapper.class);
    private final VoucherChangeLogService service =
            new VoucherChangeLogService(mapper, new ArchiveCryptoService("legacy"));
    private final List<ArVoucherChangeLog> store = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong();

    @BeforeEach
    void setUp() {
        TenantContext.set(7L);
        when(mapper.selectChainTail(anyLong(), anyString(), anyLong())).thenAnswer(invocation ->
                store.isEmpty() ? null : store.get(store.size() - 1));
        doAnswer(invocation -> {
            ArVoucherChangeLog row = invocation.getArgument(0);
            row.setId(ids.incrementAndGet());
            store.add(row);
            return 1;
        }).when(mapper).insert(any(ArVoucherChangeLog.class));
        when(mapper.selectList(any())).thenAnswer(invocation -> store);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void diffReportsOnlyChangedFieldsWithChineseLabels() {
        ArStandardVoucher before = voucher(new BigDecimal("100.00"), "甲公司");
        ArStandardVoucher after = voucher(new BigDecimal("120.00"), "甲公司");

        List<VoucherChangeLogService.FieldChange> changes = service.diff(
                service.snapshotStandard(before), service.snapshotStandard(after),
                service.fieldsOf(VoucherChangeLogService.BizType.STANDARD_VOUCHER));

        assertEquals(1, changes.size());
        assertEquals("amount", changes.get(0).field());
        assertEquals("金额", changes.get(0).label());
        assertEquals("100.00", changes.get(0).oldValue());
        assertEquals("120.00", changes.get(0).newValue());
    }

    @Test
    void recordChainsRowsAndVerifyPasses() {
        List<VoucherChangeLogService.FieldChange> changes = List.of(
                new VoucherChangeLogService.FieldChange("amount", "金额", "100.00", "120.00"),
                new VoucherChangeLogService.FieldChange("sellerName", "销方 / 收款方", "甲公司", "乙公司"));

        assertEquals(2, service.record(VoucherChangeLogService.BizType.STANDARD_VOUCHER, 11L, changes, "更正录入错误"));

        assertEquals(1L, store.get(0).getChangeSeq());
        assertEquals("0".repeat(64), store.get(0).getPrevHash());
        assertEquals(2L, store.get(1).getChangeSeq());
        assertEquals(store.get(0).getRowHash(), store.get(1).getPrevHash());
        assertEquals("SYSTEM", store.get(0).getChangedByName());

        Map<String, Object> verified = service.verify(VoucherChangeLogService.BizType.STANDARD_VOUCHER, 11L);
        assertTrue((Boolean) verified.get("valid"), String.valueOf(verified.get("issues")));
        assertEquals(2L, verified.get("lastSeq"));
    }

    @Test
    void tamperingBreaksTheChain() {
        service.record(VoucherChangeLogService.BizType.STANDARD_VOUCHER, 11L,
                List.of(new VoucherChangeLogService.FieldChange("amount", "金额", "100.00", "120.00")), "更正");
        // 模拟有人直接改库改掉了新值
        store.get(0).setNewValue("99.00");

        Map<String, Object> verified = service.verify(VoucherChangeLogService.BizType.STANDARD_VOUCHER, 11L);

        assertFalse((Boolean) verified.get("valid"));
        assertTrue(verified.get("issues").toString().contains("行哈希不匹配"));
    }

    private static ArStandardVoucher voucher(BigDecimal amount, String seller) {
        ArStandardVoucher row = new ArStandardVoucher();
        row.setVoucherKind("DIGITAL_INVOICE");
        row.setVoucherUniqueNo("INV-001");
        row.setVoucherNo("记-001");
        row.setIssueDate(LocalDate.of(2026, 11, 1));
        row.setAmount(amount);
        row.setSellerName(seller);
        row.setParseStatus("PARSED");
        return row;
    }
}
