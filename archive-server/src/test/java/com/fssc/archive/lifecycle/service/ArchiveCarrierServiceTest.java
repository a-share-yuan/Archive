package com.fssc.archive.lifecycle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.lifecycle.entity.ArchiveCarrier;
import com.fssc.archive.lifecycle.entity.ArBoxing;
import com.fssc.archive.lifecycle.mapper.ArchiveCarrierMapper;
import com.fssc.archive.lifecycle.mapper.ArBoxingMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

class ArchiveCarrierServiceTest {

    @Test
    void addPaperCopyLinksElectronicOriginalAndBindsBox() {
        OpArchive archive = archive(ArchiveCarrier.ELECTRONIC);
        ArchiveCarrier original = carrier(ArchiveCarrier.ELECTRONIC, ArchiveCarrier.ORIGINAL, null);
        ArArchiveBox box = box();
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(carrierMapper.selectOne(any())).thenReturn(original, null);
        when(boxMapper.selectById(10L)).thenReturn(box);
        when(shelfMapper.selectById(20L)).thenReturn(shelf("NORMAL"));
        when(carrierMapper.insert(any(ArchiveCarrier.class))).thenAnswer(inv -> {
            ((ArchiveCarrier) inv.getArgument(0)).setId(77L);
            return 1;
        });

        ArchiveCarrier copy = service().addPaperCopy(1L, 10L, "打印件归档");

        assertEquals(77L, copy.getId());
        assertEquals(ArchiveCarrier.PAPER, copy.getCarrierType());
        assertEquals(ArchiveCarrier.PRINT_COPY, copy.getCarrierRole());
        assertEquals(original.getId(), copy.getLinkedCarrierId());
        assertEquals(10L, copy.getBoxId());
        verify(boxMapper).update(isNull(), any());
        verify(boxingMapper).insert(any(ArBoxing.class));
    }

    @Test
    void addPaperCopyAllowedForPaperVolume() {
        ArchiveCarrier original = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.ORIGINAL, null);
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.PAPER));
        when(carrierMapper.selectOne(any())).thenReturn(original, null);
        when(carrierMapper.insert(any(ArchiveCarrier.class))).thenAnswer(inv -> {
            ((ArchiveCarrier) inv.getArgument(0)).setId(78L);
            return 1;
        });

        ArchiveCarrier copy = service().addPaperCopy(1L, null, "另存一份交上级");

        assertEquals(78L, copy.getId());
        assertEquals(ArchiveCarrier.PRINT_COPY, copy.getCarrierRole());
        assertEquals(original.getId(), copy.getLinkedCarrierId());
    }

    @Test
    void addPaperCopyRejectedWhenArchiveDisposed() {
        OpArchive archive = archive(ArchiveCarrier.ELECTRONIC);
        archive.setLifecycleStage(ArchiveLifecycleService.DISPOSING);
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(BizException.class, () -> service().addPaperCopy(1L, null, null));

        verify(carrierMapper, never()).insert(any(ArchiveCarrier.class));
    }

    @Test
    void addElectronicCopyRequiresStorageInfo() {
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.PAPER));

        assertThrows(BizException.class,
                () -> service().addElectronicCopy(1L, " ", null, null, null, null));

        verify(carrierMapper, never()).insert(any(ArchiveCarrier.class));
    }

    @Test
    void addElectronicCopyLinksPaperOriginal() {
        ArchiveCarrier original = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.ORIGINAL, null);
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.PAPER));
        when(carrierMapper.selectOne(any())).thenReturn(original, null);
        when(carrierMapper.insert(any(ArchiveCarrier.class))).thenAnswer(inv -> {
            ((ArchiveCarrier) inv.getArgument(0)).setId(88L);
            return 1;
        });

        ArchiveCarrier copy = service().addElectronicCopy(1L, "影像系统", "/2026/12", "BK-01", "每月", null);

        assertEquals(88L, copy.getId());
        assertEquals(ArchiveCarrier.ELECTRONIC, copy.getCarrierType());
        assertEquals(ArchiveCarrier.DIGITIZED_COPY, copy.getCarrierRole());
        assertEquals(original.getId(), copy.getLinkedCarrierId());
        assertEquals("影像系统", copy.getStorageSystem());
    }

    @Test
    void ensureOriginalCreatesElectronicCarrier() {
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.ELECTRONIC));
        when(carrierMapper.selectOne(any())).thenReturn(null);
        when(carrierMapper.insert(any(ArchiveCarrier.class))).thenAnswer(inv -> {
            ((ArchiveCarrier) inv.getArgument(0)).setId(99L);
            return 1;
        });

        ArchiveCarrier original = service().ensureOriginal(archive(ArchiveCarrier.ELECTRONIC));

        assertEquals(99L, original.getId());
        assertEquals(ArchiveCarrier.ORIGINAL, original.getCarrierRole());
        assertEquals(ArchiveCarrier.ACTIVE, original.getStatus());
        assertEquals("本系统电子档案库", original.getStorageSystem());
    }

    @Test
    void withdrawRejectsOriginal() {
        ArchiveCarrier original = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.ORIGINAL, null);
        when(carrierMapper.selectById(5L)).thenReturn(original);

        assertThrows(BizException.class, () -> service().withdraw(5L, "误登记"));

        verify(carrierMapper, never()).updateById(any(ArchiveCarrier.class));
    }

    @Test
    void updateStorageRejectsPaperCarrier() {
        ArchiveCarrier paper = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.ORIGINAL, null);
        when(carrierMapper.selectById(5L)).thenReturn(paper);

        assertThrows(BizException.class,
                () -> service().updateStorage(5L, "系统", "/a", null, null));

        verify(carrierMapper, never()).updateById(any(ArchiveCarrier.class));
    }

    @Test
    void bindBoxRejectsElectronicCarrier() {
        ArchiveCarrier electronic = carrier(ArchiveCarrier.ELECTRONIC, ArchiveCarrier.ORIGINAL, null);
        when(carrierMapper.selectById(5L)).thenReturn(electronic);

        assertThrows(BizException.class, () -> service().bindBox(5L, 10L, null));

        verify(boxMapper, never()).updateById(any(ArArchiveBox.class));
    }

    @Test
    void unbindRejectsSealedBoxInShelvedStage() {
        ArchiveCarrier copy = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.PRINT_COPY, 10L);
        ArArchiveBox box = box();
        box.setStatus("SEALED");
        OpArchive archive = archive(ArchiveCarrier.ELECTRONIC);
        archive.setLifecycleStage(ArchiveLifecycleService.SHELVED);
        when(carrierMapper.selectById(5L)).thenReturn(copy);
        when(boxMapper.selectById(10L)).thenReturn(box);
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(BizException.class, () -> service().unbindBox(5L, null));

        verify(carrierMapper, never()).updateById(any(ArchiveCarrier.class));
        verify(shelfMapper, never()).selectById(anyLong());
    }

    @Test
    void unbindRejectsDestroyedBox() {
        ArchiveCarrier copy = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.PRINT_COPY, 10L);
        ArArchiveBox box = box();
        box.setStatus("DESTROYED");
        when(carrierMapper.selectById(5L)).thenReturn(copy);
        when(boxMapper.selectById(10L)).thenReturn(box);
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.ELECTRONIC));

        assertThrows(BizException.class, () -> service().unbindBox(5L, null));

        verify(carrierMapper, never()).updateById(any(ArchiveCarrier.class));
    }

    @Test
    void withdrawRejectedWhenArchiveDisposing() {
        ArchiveCarrier copy = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.PRINT_COPY, null);
        OpArchive archive = archive(ArchiveCarrier.ELECTRONIC);
        archive.setLifecycleStage(ArchiveLifecycleService.DISPOSING);
        when(carrierMapper.selectById(5L)).thenReturn(copy);
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(BizException.class, () -> service().withdraw(5L, "误登记"));

        verify(carrierMapper, never()).updateById(any(ArchiveCarrier.class));
    }

    @Test
    void disposeAllReleasesBoxAndMarksEveryCarrierDisposed() {
        ArchiveCarrier original = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.ORIGINAL, 10L);
        ArchiveCarrier digitized = carrier(ArchiveCarrier.ELECTRONIC, ArchiveCarrier.DIGITIZED_COPY, null);
        digitized.setId(2L);
        when(carrierMapper.selectList(any())).thenReturn(List.of(original, digitized));
        when(boxMapper.selectById(10L)).thenReturn(box());
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.PAPER));

        service().disposeAll(1L, "保管期满");

        assertEquals(ArchiveCarrier.DISPOSED, original.getStatus());
        assertNull(original.getBoxId());
        assertTrue(original.getRemark().contains("随卷销毁"));
        assertEquals(ArchiveCarrier.DISPOSED, digitized.getStatus());
        verify(boxMapper).update(isNull(), any());
        verify(carrierMapper, org.mockito.Mockito.times(2)).updateById(any(ArchiveCarrier.class));
    }

    @Test
    void confirmClearsMigrationRemark() {
        ArchiveCarrier copy = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.PRINT_COPY, 10L);
        copy.setRemark("历史装盒记录迁移：请核实是否存在纸质副本，不存在可撤销");
        when(carrierMapper.selectById(5L)).thenReturn(copy);
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveCarrier.ELECTRONIC));

        ArchiveCarrier confirmed = service().confirm(5L, "盒内确有实物");

        assertEquals(ArchiveCarrier.ACTIVE, confirmed.getStatus());
        assertTrue(confirmed.getRemark().contains("已核实"));
        verify(carrierMapper).updateById(copy);
    }

    @Test
    void confirmRejectedForWithdrawnCarrier() {
        ArchiveCarrier copy = carrier(ArchiveCarrier.PAPER, ArchiveCarrier.PRINT_COPY, null);
        copy.setStatus(ArchiveCarrier.WITHDRAWN);
        when(carrierMapper.selectById(5L)).thenReturn(copy);

        assertThrows(BizException.class, () -> service().confirm(5L, null));

        verify(carrierMapper, never()).updateById(any(ArchiveCarrier.class));
    }

    private ArchiveCarrierService service() {
        return new ArchiveCarrierService(carrierMapper, archiveMapper, boxMapper, shelfMapper, boxingMapper);
    }

    private static OpArchive archive(String carrierType) {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setCarrierType(carrierType);
        return archive;
    }

    private static ArchiveCarrier carrier(String type, String role, Long boxId) {
        ArchiveCarrier carrier = new ArchiveCarrier();
        carrier.setId(1L);
        carrier.setArchiveId(1L);
        carrier.setCarrierType(type);
        carrier.setCarrierRole(role);
        carrier.setBoxId(boxId);
        carrier.setStatus(ArchiveCarrier.ACTIVE);
        carrier.setCreateTime(LocalDateTime.now());
        carrier.setUpdateTime(LocalDateTime.now());
        return carrier;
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

    private final ArchiveCarrierMapper carrierMapper = mock(ArchiveCarrierMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArArchiveBoxMapper boxMapper = mock(ArArchiveBoxMapper.class);
    private final ArShelfMapper shelfMapper = mock(ArShelfMapper.class);
    private final ArBoxingMapper boxingMapper = mock(ArBoxingMapper.class);
}
