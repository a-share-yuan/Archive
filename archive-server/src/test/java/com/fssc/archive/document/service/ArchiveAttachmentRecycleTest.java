package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.storage.ArchiveStorageRouter;

class ArchiveAttachmentRecycleTest {

    private final ArchiveAttachmentMapper attachmentMapper = mock(ArchiveAttachmentMapper.class);
    private final OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArchiveSearchIndexService searchIndexService = mock(ArchiveSearchIndexService.class);
    private final ArchiveIntegrityService integrityService = mock(ArchiveIntegrityService.class);
    private final ArchiveStorageRouter storage = mock(ArchiveStorageRouter.class);

    @BeforeAll
    static void initTableInfo() {
        init(ArchiveAttachmentMapper.class, ArchiveAttachment.class);
        init(OpArchiveItemMapper.class, OpArchiveItem.class);
    }

    private static void init(Class<?> mapper, Class<?> entity) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(mapper.getName());
        TableInfoHelper.initTableInfo(assistant, entity);
    }

    @BeforeEach
    void setUp() {
        TenantContext.set(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ArchiveAttachmentService service() {
        return new ArchiveAttachmentService(attachmentMapper, itemMapper, archiveMapper,
                searchIndexService, integrityService, storage);
    }

    private ArchiveAttachment deleted(long id, LocalDateTime at) {
        ArchiveAttachment row = new ArchiveAttachment();
        row.setId(id);
        row.setTenantId(1L);
        row.setArchiveId(10L);
        row.setItemId(20L);
        row.setFileName("发票.pdf");
        row.setFileUrl("file-" + id + ".pdf");
        row.setDeletedAt(at);
        row.setDelFlag(1);
        return row;
    }

    @Test
    void recyclePageOnlyReturnsRowsInsideRetentionWindow() {
        when(attachmentMapper.selectDeleted(1L)).thenReturn(List.of(
                deleted(1L, LocalDateTime.now()),
                deleted(2L, LocalDateTime.now().minusDays(31))));

        var page = service().recyclePage(1, 20);

        assertEquals(1, page.getTotal());
        assertEquals(1L, page.getList().get(0).getId());
    }

    @Test
    void restoreReattachesProjectionAndRejectsExpired() {
        ArchiveAttachment recent = deleted(1L, LocalDateTime.now());
        when(attachmentMapper.selectDeletedById(1L, 1L)).thenReturn(recent);
        when(archiveMapper.selectById(10L)).thenReturn(new OpArchive());
        OpArchiveItem item = new OpArchiveItem();
        item.setId(20L);
        item.setArchiveId(10L);
        item.setFileIds("");
        when(itemMapper.selectById(20L)).thenReturn(item);
        when(attachmentMapper.restoreById(1L, 1L)).thenReturn(1);
        when(attachmentMapper.selectList(any())).thenReturn(List.of(recent));

        service().restoreAttachment(10L, 1L);

        verify(attachmentMapper).restoreById(1L, 1L);
        verify(itemMapper).update(isNull(), any());

        ArchiveAttachment expired = deleted(2L, LocalDateTime.now().minusDays(31));
        expired.setId(2L);
        when(attachmentMapper.selectDeletedById(1L, 2L)).thenReturn(expired);
        assertThrows(BizException.class, () -> service().restoreAttachment(10L, 2L));
    }

    @Test
    void purgeDeletesStorageObjectAndRow() throws Exception {
        when(attachmentMapper.selectDeletedById(1L, 1L)).thenReturn(deleted(1L, LocalDateTime.now()));

        service().purgeAttachment(1L);

        verify(storage).delete("file-1.pdf");
        verify(attachmentMapper).purgeById(1L, 1L);
    }
}
