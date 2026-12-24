package com.fssc.archive.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.entity.ArVoucherReconcile;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.inbound.mapper.ArVoucherReconcileMapper;
import com.fssc.archive.inbound.service.VoucherChangeLogService.BizType;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.VoucherBrief;

class VoucherReconcileServiceTest {

    private final ArVoucherReconcileMapper reconcileMapper = mock(ArVoucherReconcileMapper.class);
    private final ArStandardVoucherMapper standardMapper = mock(ArStandardVoucherMapper.class);
    private final ArEInvoiceMapper invoiceMapper = mock(ArEInvoiceMapper.class);
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class);
    private final VoucherReconcileService service =
            new VoucherReconcileService(reconcileMapper, standardMapper, invoiceMapper, accounting);

    @BeforeEach
    void setUp() {
        TenantContext.set(7L);
        // 单测环境没有 MyBatis 的 Mapper 扫描，Lambda 列解析缓存要手工初始化（set() 会立即取列名）
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new com.baomidou.mybatisplus.core.MybatisMapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                ArVoucherReconcile.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new com.baomidou.mybatisplus.core.MybatisMapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                ArStandardVoucher.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new com.baomidou.mybatisplus.core.MybatisMapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                com.fssc.archive.inbound.entity.ArEInvoice.class);
        when(reconcileMapper.selectOne(any())).thenReturn(null);
        when(reconcileMapper.insert(any(ArVoucherReconcile.class))).thenReturn(1);
        when(standardMapper.update(any(), any())).thenReturn(1);
        when(invoiceMapper.update(any(), any())).thenReturn(1);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void amountAndPeriodMatchGivesMatch() {
        when(standardMapper.selectById(11L)).thenReturn(voucher(new BigDecimal("100.00"),
                new BigDecimal("6.00"), LocalDate.of(2026, 11, 5)));
        when(accounting.findVoucherByNo(7L, "记-001"))
                .thenReturn(new VoucherBrief(99L, "记-001", "2026-11-30", "2026-11",
                        1L, null, new BigDecimal("106.00")));

        var outcome = service.run(BizType.STANDARD_VOUCHER, 11L);

        assertEquals(VoucherReconcileService.MATCH, outcome.status());
        assertTrue(outcome.rules().stream().allMatch(rule -> VoucherReconcileService.PASS.equals(rule.getStatus())));
    }

    @Test
    void amountMismatchBlocksWithDiff() {
        when(standardMapper.selectById(11L)).thenReturn(voucher(new BigDecimal("100.00"),
                new BigDecimal("6.00"), LocalDate.of(2026, 11, 5)));
        when(accounting.findVoucherByNo(7L, "记-001"))
                .thenReturn(new VoucherBrief(99L, "记-001", "2026-11-30", "2026-11",
                        1L, null, new BigDecimal("1000.00")));

        var outcome = service.run(BizType.STANDARD_VOUCHER, 11L);

        assertEquals(VoucherReconcileService.DIFF, outcome.status());
        ArVoucherReconcile amountRule = outcome.rules().stream()
                .filter(rule -> VoucherReconcileService.RULE_AMOUNT_MATCH.equals(rule.getRuleCode()))
                .findFirst().orElseThrow();
        assertEquals(VoucherReconcileService.DIFF, amountRule.getStatus());
        assertTrue(amountRule.getMessage().contains("894"));
    }

    @Test
    void missingVoucherDegradesToSkipInsteadOfBlocking() {
        when(standardMapper.selectById(11L)).thenReturn(voucher(new BigDecimal("100.00"),
                new BigDecimal("6.00"), LocalDate.of(2026, 11, 5)));
        when(accounting.findVoucherByNo(anyLong(), anyString())).thenReturn(null);

        var outcome = service.run(BizType.STANDARD_VOUCHER, 11L);

        assertEquals(VoucherReconcileService.SKIP, outcome.status());
        assertTrue(outcome.rules().stream()
                .allMatch(rule -> VoucherReconcileService.SKIP.equals(rule.getStatus())));
    }

    @Test
    void invoicePeriodLaterThanVoucherPeriodIsDiff() {
        when(standardMapper.selectById(11L)).thenReturn(voucher(new BigDecimal("100.00"),
                new BigDecimal("6.00"), LocalDate.of(2026, 12, 2)));
        when(accounting.findVoucherByNo(7L, "记-001"))
                .thenReturn(new VoucherBrief(99L, "记-001", "2026-11-30", "2026-11",
                        1L, null, new BigDecimal("106.00")));

        var outcome = service.run(BizType.STANDARD_VOUCHER, 11L);

        assertEquals(VoucherReconcileService.DIFF, outcome.status());
        ArVoucherReconcile periodRule = outcome.rules().stream()
                .filter(rule -> VoucherReconcileService.RULE_PERIOD_MATCH.equals(rule.getRuleCode()))
                .findFirst().orElseThrow();
        assertEquals(VoucherReconcileService.DIFF, periodRule.getStatus());
        assertTrue(periodRule.getMessage().contains("跨期"));
    }

    @Test
    void handlingDiffRequiresRemarkAndPendingRows() {
        assertThrows(BizException.class,
                () -> service.handle(BizType.STANDARD_VOUCHER, 11L, "CONFIRM", " "));

        when(reconcileMapper.update(any(), any())).thenReturn(0);
        assertThrows(BizException.class,
                () -> service.handle(BizType.STANDARD_VOUCHER, 11L, "CONFIRM", "领导已批准，差异属汇率折算"));
    }

    private static ArStandardVoucher voucher(BigDecimal amount, BigDecimal tax, LocalDate issueDate) {
        ArStandardVoucher row = new ArStandardVoucher();
        row.setId(11L);
        row.setVoucherKind("DIGITAL_INVOICE");
        row.setVoucherUniqueNo("INV-001");
        row.setVoucherNo("记-001");
        row.setIssueDate(issueDate);
        row.setAmount(amount);
        row.setTaxAmount(tax);
        return row;
    }
}
