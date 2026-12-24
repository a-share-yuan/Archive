package com.fssc.archive.shelf.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

class LayoutCodeServiceTest {

    private final ArShelfMapper shelfMapper = mock(ArShelfMapper.class);
    private final ArArchiveBoxMapper boxMapper = mock(ArArchiveBoxMapper.class);

    private LayoutCodeService service() {
        return new LayoutCodeService(shelfMapper, boxMapper,
                "{area}-{row:2}-{col:2}-{layer:2}", "BX-{year}-{seq:3}");
    }

    @Test
    void suggestShelfCodePadsSegments() {
        when(shelfMapper.selectCount(any())).thenReturn(0L);

        assertEquals("A-03-02-15", service().suggestShelfCode(" a ", 3, 2, 15));
    }

    @Test
    void suggestShelfCodeRejectsBlankAreaAndDuplicate() {
        assertThrows(BizException.class, () -> service().suggestShelfCode(" ", 1, 1, 1));
        when(shelfMapper.selectCount(any())).thenReturn(1L);
        assertThrows(BizException.class, () -> service().suggestShelfCode("A", 3, 2, 15));
    }

    @Test
    void suggestBoxCodeContinuesAfterHighestSequence() {
        ArArchiveBox first = new ArArchiveBox();
        first.setBoxNo("BX-2026-001");
        ArArchiveBox second = new ArArchiveBox();
        second.setBoxNo("BX-2026-007");
        ArArchiveBox manual = new ArArchiveBox();
        manual.setBoxNo("CUSTOM-2026-999");
        when(boxMapper.selectList(any())).thenReturn(List.of(first, second, manual));

        assertEquals("BX-2026-008", service().suggestBoxCode(2026));
    }

    @Test
    void suggestBoxCodeStartsAtOneWhenNoHistory() {
        when(boxMapper.selectList(any())).thenReturn(List.of());

        assertEquals("BX-2027-001", service().suggestBoxCode(2027));
    }
}
