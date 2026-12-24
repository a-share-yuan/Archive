package com.fssc.archive.shelf.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

class ShelfLabelServiceTest {

    private final ArArchiveBoxMapper boxMapper = mock(ArArchiveBoxMapper.class);
    private final ArShelfMapper shelfMapper = mock(ArShelfMapper.class);

    private ShelfLabelService service() {
        return new ShelfLabelService(boxMapper, shelfMapper, "http://localhost:8097/");
    }

    @Test
    void createsCode128AndQrForBox() {
        ArArchiveBox box = new ArArchiveBox();
        box.setId(9L);
        box.setBoxNo("BX-2026-001");
        box.setArchiveYear(2026);
        box.setVolumeCount(3);
        box.setShelfId(5L);
        ArShelf shelf = new ArShelf();
        shelf.setId(5L);
        shelf.setShelfCode("A-03-02-15");
        shelf.setAreaName("一号库房");
        when(boxMapper.selectById(9L)).thenReturn(box);
        when(shelfMapper.selectById(5L)).thenReturn(shelf);

        ShelfLabelService.BoxLabel label = service().createBoxLabel(9L);

        assertEquals("BX-2026-001", label.boxNo());
        assertEquals("A-03-02-15", label.shelfCode());
        assertTrue(label.barcodeImage().startsWith("data:image/png;base64,"));
        assertTrue(label.qrImage().startsWith("data:image/png;base64,"));
        assertEquals("http://localhost:8097/#/shelf?boxNo=BX-2026-001", label.qrText());
    }

    @Test
    void rejectsMissingBox() {
        when(boxMapper.selectById(404L)).thenReturn(null);

        assertThrows(BizException.class, () -> service().createBoxLabel(404L));
    }
}
