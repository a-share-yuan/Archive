package com.fssc.archive.lifecycle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.config.Jackson2ObjectMapperConfig;
import com.fssc.archive.lifecycle.entity.ArFascicle;
import com.fssc.archive.lifecycle.entity.ArPrintJob;
import com.fssc.archive.lifecycle.mapper.ArFascicleMapper;
import com.fssc.archive.lifecycle.mapper.ArPrintJobMapper;
import com.fssc.archive.shelf.service.ShelfService;

class ArchiveFascicleServiceTest {

    @Test
    void generateBindsItemsAfterFascicleIdsAreAssigned() {
        ArFascicleMapper fascicleMapper = mock(ArFascicleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);

        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setLifecycleStage(ArchiveLifecycleService.SUBMITTED);
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(fascicleMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.selectList(any())).thenReturn(List.of(
                item(11L, 1, "INVOICE", 3),
                item(12L, 2, "INVOICE", 2),
                item(13L, 3, "BILL", 4)));

        AtomicLong nextId = new AtomicLong(100L);
        doAnswer(invocation -> {
            ArFascicle fascicle = invocation.getArgument(0);
            fascicle.setId(nextId.incrementAndGet());
            return 1;
        }).when(fascicleMapper).insert(any(ArFascicle.class));
        List<Long> assignedFascicleIds = new ArrayList<>();
        doAnswer(invocation -> {
            OpArchiveItem bind = invocation.getArgument(0);
            assignedFascicleIds.add(bind.getFascicleId());
            return 1;
        }).when(itemMapper).update(any(OpArchiveItem.class), any(Wrapper.class));

        ArchiveFascicleService service = new ArchiveFascicleService(
                fascicleMapper, mock(ArPrintJobMapper.class), archiveMapper, itemMapper,
                mock(ArchiveLifecycleService.class), mock(ShelfService.class), new ObjectMapper());
        List<ArFascicle> result = service.generate(1L, 2);

        assertEquals(2, result.size());
        assertEquals(List.of(101L, 101L, 102L), assignedFascicleIds);
        for (Long fascicleId : assignedFascicleIds) {
            assertNotNull(fascicleId);
        }
        assertEquals("INVOICE", result.get(0).getFascicleType());
        assertEquals("ARCHIVE", result.get(1).getFascicleType());
        assertEquals(1, result.get(0).getPageFrom());
        assertEquals(5, result.get(0).getPageTo());
        assertEquals(6, result.get(1).getPageFrom());
        assertEquals(9, result.get(1).getPageTo());
        assertEquals(2, archive.getFascicleCount());
    }

    @Test
    void printDataIncludesCompletePhysicalLocation() {
        ArFascicleMapper fascicleMapper = mock(ArFascicleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
        ShelfService shelfService = mock(ShelfService.class);
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setCarrierType("PAPER");
        Map<String, Object> location = Map.of(
                "shelfCode", "B-09-09-09",
                "boxNo", "BX-2026-012",
                "areaName", "异地库房",
                "rowNo", 9,
                "colNo", 9,
                "layerNo", 9);
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(itemMapper.selectList(any())).thenReturn(List.of());
        when(fascicleMapper.selectList(any())).thenReturn(List.of());
        when(shelfService.locationOf(1L)).thenReturn(location);
        ArchiveFascicleService service = new ArchiveFascicleService(
                fascicleMapper, mock(ArPrintJobMapper.class), archiveMapper, itemMapper,
                mock(ArchiveLifecycleService.class), shelfService, new ObjectMapper());

        Map<String, Object> data = service.printData(1L, null);
        Map<?, ?> head = (Map<?, ?>) data.get("archive");

        assertEquals(location, head.get("location"));
    }

    @Test
    void printSerializesFascicleTimestampsAndMarksCoverPrinted() {
        ArFascicleMapper fascicleMapper = mock(ArFascicleMapper.class);
        ArPrintJobMapper printJobMapper = mock(ArPrintJobMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
        ShelfService shelfService = mock(ShelfService.class);
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setCarrierType("PAPER");
        ArFascicle fascicle = new ArFascicle();
        fascicle.setId(1L);
        fascicle.setArchiveId(1L);
        fascicle.setCreateTime(LocalDateTime.of(2026, 11, 29, 8, 30));
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(itemMapper.selectList(any())).thenReturn(List.of());
        when(fascicleMapper.selectList(any())).thenReturn(List.of(fascicle));
        when(fascicleMapper.selectById(1L)).thenReturn(fascicle);
        when(shelfService.locationOf(1L)).thenReturn(Map.of("shelfCode", ""));
        ObjectMapper objectMapper = new Jackson2ObjectMapperConfig().archiveJackson2ObjectMapper();
        ArchiveFascicleService service = new ArchiveFascicleService(
                fascicleMapper, printJobMapper, archiveMapper, itemMapper,
                mock(ArchiveLifecycleService.class), shelfService, objectMapper);

        service.print(1L, 1L, ArchiveFascicleService.ARCHIVE_COVER, 1);

        ArgumentCaptor<ArPrintJob> job = ArgumentCaptor.forClass(ArPrintJob.class);
        verify(printJobMapper).insert(job.capture());
        assertTrue(job.getValue().getContentJson().contains("2026-11-29T08:30:00"));
        assertNotNull(fascicle.getCoverPrintedAt());
    }

    private static OpArchiveItem item(Long id, int seqNo, String billType, int pageCount) {
        OpArchiveItem item = new OpArchiveItem();
        item.setId(id);
        item.setArchiveId(1L);
        item.setSeqNo(seqNo);
        item.setBillType(billType);
        item.setPageCount(pageCount);
        return item;
    }
}
