package com.fssc.archive.lifecycle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.lifecycle.entity.ArBoxing;
import com.fssc.archive.lifecycle.mapper.ArBoxOperationMapper;
import com.fssc.archive.lifecycle.mapper.ArBoxingMapper;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.sys.SysAdminService;

class ArchiveBoxingServiceTest {

    @Test
    void shelveBindsVolumeSealsBoxAndAdvancesWithShelfCode() {
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING);
        ArArchiveBox box = box();
        ArShelf shelf = shelf("NORMAL");
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(boxMapper.selectById(10L)).thenReturn(box);
        when(shelfMapper.selectById(20L)).thenReturn(shelf);
        when(boxMapper.update(isNull(), any())).thenReturn(1);

        service().shelve(1L, 10L, true);

        assertEquals(10L, archive.getBoxId());
        assertEquals(3, box.getVolumeCount());
        assertEquals("SEALED", box.getStatus());
        assertNotNull(box.getSealedAt());
        assertEquals("A-03-02-15", box.getShelfCode());
        assertNotNull(archive.getShelvedAt());
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.SHELVED,
                "实物入柜 盒=BX-2026-001 货架=A-03-02-15");
        verify(boxingMapper, times(2)).insert(any(ArBoxing.class));
    }

    @Test
    void bindRejectsBoxWithoutShelf() {
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING);
        ArArchiveBox box = box();
        box.setShelfId(null);
        box.setShelfCode(null);
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(boxMapper.selectById(10L)).thenReturn(box);

        assertThrows(BizException.class, () -> service().bindToBox(1L, 10L));

        verify(archiveMapper, never()).updateById(any(OpArchive.class));
        verify(boxMapper, never()).updateById(any(ArArchiveBox.class));
    }

    @Test
    void bindRejectsDisabledShelf() {
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING);
        ArArchiveBox box = box();
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(boxMapper.selectById(10L)).thenReturn(box);
        when(shelfMapper.selectById(20L)).thenReturn(shelf("DISABLED"));

        assertThrows(BizException.class, () -> service().bindToBox(1L, 10L));

        verify(archiveMapper, never()).updateById(any(OpArchive.class));
        verify(boxMapper, never()).updateById(any(ArArchiveBox.class));
    }

    @Test
    void bindRejectsElectronicCarrier() {
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING);
        archive.setCarrierType("ELECTRONIC");
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(BizException.class, () -> service().bindToBox(1L, 10L));

        verify(archiveMapper, never()).updateById(any(OpArchive.class));
        verify(boxMapper, never()).updateById(any(ArArchiveBox.class));
    }

    @Test
    void shelveElectronicSkipsBoxAndAdvances() {
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING);
        archive.setCarrierType("ELECTRONIC");
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        service().shelve(1L, null, false);

        assertNull(archive.getBoxId());
        assertNotNull(archive.getShelvedAt());
        verify(boxingMapper).insert(any(ArBoxing.class));
        verify(boxMapper, never()).updateById(any(ArArchiveBox.class));
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.SHELVED, "电子入柜（系统存储）");
    }

    private ArchiveBoxingService service() {
        return new ArchiveBoxingService(archiveMapper, boxMapper, shelfMapper, boxingMapper,
                boxOperationMapper, handoverMapper, lifecycleService, sysAdminService, shelfService,
                accountingSystemPort, carrierService);
    }

    private static OpArchive archive(String stage) {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setCarrierType("PAPER");
        archive.setLifecycleStage(stage);
        return archive;
    }

    private static ArArchiveBox box() {
        ArArchiveBox box = new ArArchiveBox();
        box.setId(10L);
        box.setBoxNo("BX-2026-001");
        box.setShelfId(20L);
        box.setShelfCode("A-03-02-15");
        box.setVolumeCount(2);
        box.setStatus("OPEN");
        return box;
    }

    private static ArShelf shelf(String status) {
        ArShelf shelf = new ArShelf();
        shelf.setId(20L);
        shelf.setShelfCode("A-03-02-15");
        shelf.setCapacity(6);
        shelf.setUsedCount(2);
        shelf.setStatus(status);
        return shelf;
    }

    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArArchiveBoxMapper boxMapper = mock(ArArchiveBoxMapper.class);
    private final ArShelfMapper shelfMapper = mock(ArShelfMapper.class);
    private final ArBoxingMapper boxingMapper = mock(ArBoxingMapper.class);
    private final ArBoxOperationMapper boxOperationMapper = mock(ArBoxOperationMapper.class);
    private final ArHandoverMapper handoverMapper = mock(ArHandoverMapper.class);
    private final ArchiveLifecycleService lifecycleService = mock(ArchiveLifecycleService.class);
    private final SysAdminService sysAdminService = mock(SysAdminService.class);
    private final ShelfService shelfService = mock(ShelfService.class);
    private final AccountingSystemPort accountingSystemPort = mock(AccountingSystemPort.class);
    private final ArchiveCarrierService carrierService = mock(ArchiveCarrierService.class);
}
