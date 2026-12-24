package com.fssc.archive.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisMapperBuilderAssistant;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.document.event.AutoArchiveEvent;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.inbound.service.standard.DigitalInvoiceParser;
import com.fssc.archive.inbound.service.standard.StandardVoucherParserRegistry;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.VoucherBrief;

class StandardVoucherServiceTest {

    private final ArStandardVoucherMapper mapper = mock(ArStandardVoucherMapper.class);
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final VoucherChangeLogService changeLog = new VoucherChangeLogService(
            mock(com.fssc.archive.inbound.mapper.ArVoucherChangeLogMapper.class),
            new com.fssc.archive.framework.crypto.ArchiveCryptoService("legacy"));
    private final VoucherDedupService dedup = mock(VoucherDedupService.class);
    private final VoucherReconcileService reconcile = mock(VoucherReconcileService.class);
    private final StandardVoucherService service = new StandardVoucherService(mapper,
            new StandardVoucherParserRegistry(List.of(new DigitalInvoiceParser())), accounting, events,
            changeLog, dedup, reconcile);

    @BeforeEach
    void stubDedup() {
        when(dedup.checkStandard(any(), any(), any(), any()))
                .thenReturn(new VoucherDedupService.DedupResult(VoucherDedupService.NORMAL, null, null));
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void duplicateReturnsSameIdAndPreservesFullXml() {
        TenantContext.set(7L);
        AtomicReference<ArStandardVoucher> stored = new AtomicReference<>();
        when(mapper.selectPage(any(Page.class), any())).thenAnswer(invocation -> {
            ArStandardVoucher row = stored.get();
            Page<ArStandardVoucher> page = Page.of(1, 1);
            page.setRecords(row == null ? List.of() : List.of(row));
            return page;
        });
        doAnswer(invocation -> {
            ArStandardVoucher row = invocation.getArgument(0);
            row.setId(11L);
            stored.set(row);
            return 1;
        }).when(mapper).insert(any(ArStandardVoucher.class));
        when(accounting.findVoucherByNo(7L, "记-001"))
                .thenReturn(new VoucherBrief(99L, "记-001", "2026-11-01", "2026-11", 1L, null, BigDecimal.ONE));
        String xml = """
                <xbrli:xbrl xmlns:xbrli="http://www.xbrl.org/2003/instance"
                 xmlns:einv="http://xbrl.mof.gov.cn/taxonomy/2023-12-31/einv">
                  <einv:InvoiceNumber>INV-001</einv:InvoiceNumber>
                  <einv:RequestTime>2026-11-01</einv:RequestTime>
                  <einv:TotalTax-includedAmount>100.00</einv:TotalTax-includedAmount>
                  <einv:Evidence>%s</einv:Evidence>
                </xbrli:xbrl>
                """.formatted("x".repeat(70000));

        var first = service.receive(StandardVoucherKind.DIGITAL_INVOICE, xml, "记-001", "F1", "CH1");
        var second = service.receive(StandardVoucherKind.DIGITAL_INVOICE, xml, "记-001", "F1", "CH1");

        assertEquals(11L, first.id());
        assertEquals(11L, second.id());
        assertFalse(first.duplicate());
        assertTrue(second.duplicate());
        assertEquals("PARSED", first.parseStatus());
        assertEquals(99L, first.voucherId());
        assertNotNull(first.voucherUniqueNo());
        ArgumentCaptor<AutoArchiveEvent> event = ArgumentCaptor.forClass(AutoArchiveEvent.class);
        verify(events, org.mockito.Mockito.times(2)).publishEvent(event.capture());
        assertEquals(7L, event.getValue().tenantId());
        assertEquals("STANDARD_VOUCHER", event.getValue().sourceType());
        assertEquals(11L, event.getValue().sourceId());
    }

    @Test
    void failedParseUsesStableContentHashKey() {
        TenantContext.set(7L);
        AtomicReference<ArStandardVoucher> stored = new AtomicReference<>();
        when(mapper.selectPage(any(Page.class), any())).thenAnswer(invocation -> {
            ArStandardVoucher row = stored.get();
            Page<ArStandardVoucher> page = Page.of(1, 1);
            page.setRecords(row == null ? List.of() : List.of(row));
            return page;
        });
        doAnswer(invocation -> {
            ArStandardVoucher row = invocation.getArgument(0);
            row.setId(12L);
            stored.set(row);
            return 1;
        }).when(mapper).insert(any(ArStandardVoucher.class));

        var first = service.receive(StandardVoucherKind.DIGITAL_INVOICE, "<xbrli:xbrli xmlns:xbrli=\"http://www.xbrl.org/2003/instance\"/>", null, null, "CH1");
        var second = service.receive(StandardVoucherKind.DIGITAL_INVOICE, "<xbrli:xbrl xmlns:xbrli=\"http://www.xbrl.org/2003/instance\"/>", null, null, "CH1");

        assertEquals("FAILED", first.parseStatus());
        assertTrue(first.voucherUniqueNo().startsWith("FAILED-"));
        assertEquals(first.voucherUniqueNo(), second.voucherUniqueNo());
    }

    @Test
    @SuppressWarnings("unchecked")
    void traceLookupMatchesVoucherIdOrNumber() {
        TableInfoHelper.initTableInfo(new MybatisMapperBuilderAssistant(new MybatisConfiguration(), ""), ArStandardVoucher.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        service.listByVoucher("记-001", 99L);

        ArgumentCaptor<LambdaQueryWrapper<ArStandardVoucher>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertTrue(sql.contains(" OR "));
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue(99L));
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue("记-001"));
    }
}
