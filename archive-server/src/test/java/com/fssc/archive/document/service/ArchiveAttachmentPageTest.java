package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;

class ArchiveAttachmentPageTest {

    @BeforeAll
    static void initTableInfo() {
        org.apache.ibatis.builder.MapperBuilderAssistant assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ArchiveAttachmentMapper.class.getName());
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, ArchiveAttachment.class);
    }

    private final ArchiveAttachmentMapper attachmentMapper = mock(ArchiveAttachmentMapper.class);
    private final OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArchiveSearchIndexService searchIndexService = mock(ArchiveSearchIndexService.class);
    private final ArchiveIntegrityService integrityService = mock(ArchiveIntegrityService.class);

    private ArchiveAttachmentService service() {
        return new ArchiveAttachmentService(attachmentMapper, itemMapper, archiveMapper,
                searchIndexService, integrityService, mock(com.fssc.archive.storage.ArchiveStorageRouter.class));
    }

    private ArchiveAttachment attachment(long id, String name, Integer from, Integer count) {
        ArchiveAttachment row = new ArchiveAttachment();
        row.setId(id);
        row.setArchiveId(10L);
        row.setItemId(20L);
        row.setFileName(name);
        row.setPageFrom(from);
        row.setPageCount(count);
        return row;
    }

    @Test
    void updatePagesAcceptsNonOverlappingRange() {
        ArchiveAttachment self = attachment(1L, "凭证.pdf", null, null);
        ArchiveAttachment other = attachment(2L, "发票.pdf", 6, 2);
        when(attachmentMapper.selectById(1L)).thenReturn(self);
        when(attachmentMapper.selectList(any())).thenReturn(List.of(self, other));

        assertDoesNotThrow(() -> service().updatePages(10L, 1L, 1, 5));
        verify(attachmentMapper, times(1)).update(any(), any());
    }

    @Test
    void updatePagesRejectsOverlapWithSibling() {
        ArchiveAttachment self = attachment(1L, "凭证.pdf", null, null);
        ArchiveAttachment other = attachment(2L, "发票.pdf", 6, 2);
        when(attachmentMapper.selectById(1L)).thenReturn(self);
        when(attachmentMapper.selectList(any())).thenReturn(List.of(self, other));

        assertThrows(BizException.class, () -> service().updatePages(10L, 1L, 4, 3));
        verify(attachmentMapper, never()).update(any(), any());
    }

    @Test
    void updatePagesRejectsHalfRangeAndNonPositive() {
        ArchiveAttachment self = attachment(1L, "凭证.pdf", null, null);
        when(attachmentMapper.selectById(1L)).thenReturn(self);

        assertThrows(BizException.class, () -> service().updatePages(10L, 1L, 1, null));
        assertThrows(BizException.class, () -> service().updatePages(10L, 1L, 0, 2));
        verify(attachmentMapper, never()).update(any(), any());
    }

    @Test
    void updatePagesClearsWhenBothBlank() {
        ArchiveAttachment self = attachment(1L, "凭证.pdf", 1, 2);
        when(attachmentMapper.selectById(1L)).thenReturn(self);

        assertDoesNotThrow(() -> service().updatePages(10L, 1L, null, null));
        verify(attachmentMapper, times(1)).update(any(), any());
    }
}
