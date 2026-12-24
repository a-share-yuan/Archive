package com.fssc.archive.shelf.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.org.OrgGuard;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

class ShelfServiceTest {

    @BeforeEach
    void setUpTenant() {
        TenantContext.set(1L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void createBoxUpdatesShelfOccupancy() {
        ArShelf shelf = shelf("NORMAL", 2, 6);
        when(shelfMapper.selectById(20L)).thenReturn(shelf);
        when(shelfMapper.selectCount(any())).thenReturn(0L);
        ArArchiveBox box = box();

        service().createBox(box);

        assertEquals("A-03-02-15", box.getShelfCode());
        assertEquals(3, shelf.getUsedCount());
        verify(boxMapper).insert(box);
        verify(shelfMapper).updateById(shelf);
    }

    @Test
    void createBoxRejectsFullShelf() {
        when(shelfMapper.selectById(20L)).thenReturn(shelf("NORMAL", 6, 6));
        when(shelfMapper.selectCount(any())).thenReturn(0L);

        assertThrows(BizException.class, () -> service().createBox(box()));

        verify(boxMapper, never()).insert(any(ArArchiveBox.class));
        verify(shelfMapper, never()).updateById(any(ArShelf.class));
    }

    @Test
    void createBoxRejectsDisabledShelf() {
        when(shelfMapper.selectById(20L)).thenReturn(shelf("DISABLED", 2, 6));
        when(shelfMapper.selectCount(any())).thenReturn(0L);

        assertThrows(BizException.class, () -> service().createBox(box()));

        verify(boxMapper, never()).insert(any(ArArchiveBox.class));
        verify(shelfMapper, never()).updateById(any(ArShelf.class));
    }

    @Test
    void fillArchiveLocationsResolvesCompletePhysicalLocation() {
        OpArchive archive = archive();
        ArArchiveBox box = box();
        ArShelf shelf = shelf("NORMAL", 2, 6);
        shelf.setAreaName("二号库房");
        shelf.setRowNo(2);
        shelf.setColNo(1);
        shelf.setLayerNo(3);
        when(boxMapper.selectList(any())).thenReturn(List.of(box));
        when(shelfMapper.selectList(any())).thenReturn(List.of(shelf));

        service().fillArchiveLocations(List.of(archive));

        assertEquals("BX-2026-002", archive.getBoxNo());
        assertEquals("A-03-02-15", archive.getShelfCode());
        assertEquals("二号库房", archive.getAreaName());
        assertEquals(2, archive.getRowNo());
        assertEquals(1, archive.getColNo());
        assertEquals(3, archive.getLayerNo());
        assertEquals("财务办公室资料柜", archive.getPaperLocation());
    }

    @Test
    void fillArchiveLocationsFallsBackToShelfCode() {
        OpArchive archive = archive();
        ArArchiveBox box = box();
        box.setShelfId(999L);
        ArShelf shelf = shelf("NORMAL", 2, 6);
        shelf.setAreaName("异地库房");
        shelf.setRowNo(9);
        shelf.setColNo(9);
        shelf.setLayerNo(9);
        when(boxMapper.selectList(any())).thenReturn(List.of(box));
        when(shelfMapper.selectList(any())).thenReturn(List.of(shelf));

        service().fillArchiveLocations(List.of(archive));

        assertEquals("A-03-02-15", archive.getShelfCode());
        assertEquals("异地库房", archive.getAreaName());
        assertEquals(9, archive.getRowNo());
    }

    @Test
    void locationOfDoesNotUsePaperLocationAsShelfCode() {
        OpArchive archive = archive();
        archive.setBoxId(null);
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        Map<String, Object> location = service().locationOf(1L);

        assertEquals("", location.get("shelfCode"));
        assertEquals("财务办公室资料柜", location.get("paperLocation"));
    }

    private ShelfService service() {
        return new ShelfService(shelfMapper, boxMapper, archiveMapper, orgGuard);
    }

    private static OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setBoxId(10L);
        archive.setPaperLocation("财务办公室资料柜");
        return archive;
    }

    private static ArArchiveBox box() {
        ArArchiveBox box = new ArArchiveBox();
        box.setId(10L);
        box.setBoxNo("BX-2026-002");
        box.setShelfId(20L);
        box.setShelfCode("A-03-02-15");
        return box;
    }

    private static ArShelf shelf(String status, int usedCount, int capacity) {
        ArShelf shelf = new ArShelf();
        shelf.setId(20L);
        shelf.setShelfCode("A-03-02-15");
        shelf.setStatus(status);
        shelf.setUsedCount(usedCount);
        shelf.setCapacity(capacity);
        return shelf;
    }

    private final ArShelfMapper shelfMapper = mock(ArShelfMapper.class);
    private final ArArchiveBoxMapper boxMapper = mock(ArArchiveBoxMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final OrgGuard orgGuard = mock(OrgGuard.class);
}
