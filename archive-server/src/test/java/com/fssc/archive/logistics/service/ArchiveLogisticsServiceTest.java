package com.fssc.archive.logistics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.logistics.entity.ArLogistics;
import com.fssc.archive.logistics.mapper.ArLogisticsMapper;

class ArchiveLogisticsServiceTest {

    private final ArLogisticsMapper logisticsMapper = mock(ArLogisticsMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);

    @BeforeEach
    void setUp() {
        TenantContext.set(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ArchiveLogisticsService service() {
        return new ArchiveLogisticsService(logisticsMapper, archiveMapper, new ObjectMapper());
    }

    private OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setId(10L);
        archive.setArchiveNo("AR-2026-001");
        return archive;
    }

    private ArLogistics logistics(String status) {
        ArLogistics row = new ArLogistics();
        row.setId(1L);
        row.setLogisticsNo("WL-20261215-001");
        row.setArchiveId(10L);
        row.setArchiveNo("AR-2026-001");
        row.setStatus(status);
        row.setWaybillNo("SF123456789");
        row.setTraceJson("[]");
        return row;
    }

    @Test
    void createFillsNumberArchiveSnapshotAndInitialTrace() {
        when(archiveMapper.selectById(10L)).thenReturn(archive());
        when(logisticsMapper.selectList(any())).thenReturn(List.of());

        ArLogistics row = service().create(Map.of(
                "archiveId", 10L, "bizType", "borrow", "carrier", "sf",
                "sender", "档案室", "receiver", "审计部", "waybillNo", " SF001 "));

        assertTrue(row.getLogisticsNo().matches("WL-\\d{8}-001"));
        assertEquals("AR-2026-001", row.getArchiveNo());
        assertEquals("BORROW", row.getBizType());
        assertEquals("SF", row.getCarrier());
        assertEquals("SF001", row.getWaybillNo());
        assertEquals("CREATED", row.getStatus());
        assertTrue(row.getTraceJson().contains("CREATED"));
        verify(logisticsMapper, times(1)).insert(row);
    }

    @Test
    void dispatchRequiresWaybillAndRejectsDuplicate() {
        ArLogistics row = logistics("CREATED");
        row.setWaybillNo(null);
        when(logisticsMapper.selectById(1L)).thenReturn(row);

        assertThrows(BizException.class, () -> service().transition(1L, Map.of("action", "DISPATCH")));
        verify(logisticsMapper, never()).updateById(any(ArLogistics.class));

        when(logisticsMapper.selectCount(any())).thenReturn(1L);
        assertThrows(BizException.class,
                () -> service().transition(1L, Map.of("action", "DISPATCH", "waybillNo", "SF999")));
    }

    @Test
    void fullFlowAdvancesToSignedWithSignerAndTimestamp() {
        ArLogistics row = logistics("PICKED");
        when(logisticsMapper.selectById(1L)).thenReturn(row);
        when(logisticsMapper.selectCount(any())).thenReturn(0L);

        service().transition(1L, Map.of("action", "TRANSIT"));
        assertEquals("IN_TRANSIT", row.getStatus());

        service().transition(1L, Map.of("action", "SIGN", "signer", "李四", "note", "前台签收"));
        assertEquals("SIGNED", row.getStatus());
        assertEquals("李四", row.getSigner());
        assertNotNull(row.getSignedAt());
        assertTrue(row.getTraceJson().contains("SIGN"));
        verify(logisticsMapper, times(2)).updateById(row);
    }

    @Test
    void rejectAndReturnFlowAndTerminalFreeze() {
        ArLogistics row = logistics("IN_TRANSIT");
        when(logisticsMapper.selectById(1L)).thenReturn(row);

        assertThrows(BizException.class, () -> service().transition(1L, Map.of("action", "REJECT")));
        service().transition(1L, Map.of("action", "REJECT", "note", "收件人拒收"));
        assertEquals("REJECTED", row.getStatus());
        service().transition(1L, Map.of("action", "RETURN"));
        assertEquals("RETURNED", row.getStatus());

        BizException frozen = assertThrows(BizException.class,
                () -> service().transition(1L, Map.of("action", "TRACE", "note", "补录")));
        assertTrue(frozen.getMessage().contains("终态"));
    }
}
