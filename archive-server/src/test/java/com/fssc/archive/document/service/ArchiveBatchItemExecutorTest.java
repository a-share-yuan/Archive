package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.lifecycle.service.ArchiveFascicleService;
import com.fssc.archive.lifecycle.service.ArchiveHandoverService;

class ArchiveBatchItemExecutorTest {

    private final ArchiveService archiveService = mock(ArchiveService.class);
    private final ArchiveFascicleService fascicleService = mock(ArchiveFascicleService.class);
    private final ArchiveHandoverService handoverService = mock(ArchiveHandoverService.class);
    private final ArchiveBatchItemExecutor executor =
            new ArchiveBatchItemExecutor(archiveService, fascicleService, handoverService);

    @Test
    void archiveChecksVisibilityBeforeReusingOriginalArchiveGate() throws Exception {
        executor.archive(7L);

        InOrder order = inOrder(archiveService);
        order.verify(archiveService).getById(7L);
        order.verify(archiveService).archive(7L);
        Transactional transaction = ArchiveBatchItemExecutor.class
                .getMethod("archive", Long.class).getAnnotation(Transactional.class);
        assertEquals(Propagation.REQUIRES_NEW, transaction.propagation());
    }

    @Test
    void exportReusesVisibleArchiveRead() {
        OpArchive archive = new OpArchive();
        archive.setId(7L);
        when(archiveService.getById(7L)).thenReturn(archive);

        assertEquals(archive, executor.export(7L));
    }

    @Test
    void printChecksVisibilityBeforeOriginalPrintService() {
        when(fascicleService.print(7L, null, "ARCHIVE_COVER", 1)).thenReturn("PR202600001");

        assertEquals("PR202600001", executor.print(7L, "ARCHIVE_COVER", 1));
        InOrder order = inOrder(archiveService, fascicleService);
        order.verify(archiveService).getById(7L);
        order.verify(fascicleService).print(7L, null, "ARCHIVE_COVER", 1);
    }

    @Test
    void moveChecksVisibilityBeforeOriginalTransferService() {
        when(handoverService.transfer(7L, "档案室", "财务部", 8L, "移交"))
                .thenReturn(99L);

        assertEquals(99L, executor.move(7L, "档案室", "财务部", 8L, "移交"));
        InOrder order = inOrder(archiveService, handoverService);
        order.verify(archiveService).getById(7L);
        order.verify(handoverService).transfer(7L, "档案室", "财务部", 8L, "移交");
    }
}
