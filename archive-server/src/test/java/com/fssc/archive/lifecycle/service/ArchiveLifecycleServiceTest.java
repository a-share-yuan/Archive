package com.fssc.archive.lifecycle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.lifecycle.mapper.ArFascicleMapper;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.lifecycle.mapper.ArPolicyCheckMapper;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;

class ArchiveLifecycleServiceTest {

    @Test
    void advanceToDisposedDisposesCarriersInSameTransaction() {
        OpArchive archive = archive(ArchiveLifecycleService.DISPOSING, "PAPER");
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        service().advance(1L, ArchiveLifecycleService.DISPOSED, "执行销毁 DR-2026-001");

        assertEquals(ArchiveLifecycleService.DISPOSED, archive.getLifecycleStage());
        assertEquals("DISPOSED", archive.getArchiveStatus());
        verify(carrierService).disposeAll(1L, "执行销毁 DR-2026-001");
    }

    @Test
    void advanceToShelvedKeepsCarriersUntouched() {
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING, "ELECTRONIC");
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        service().advance(1L, ArchiveLifecycleService.SHELVED, "电子卷完成入柜");

        assertEquals(ArchiveLifecycleService.SHELVED, archive.getLifecycleStage());
        verify(carrierService, never()).disposeAll(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shelvedRequiresApprovedArchiveStatus() {
        // 归档审批未通过（archive_status=ARCHIVING）不得入柜——否则 syncArchiveStatus 会把卷直接变 ARCHIVED
        OpArchive archive = archive(ArchiveLifecycleService.ARCHIVING, "ELECTRONIC");
        archive.setArchiveStatus("ARCHIVING");
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(com.fssc.archive.common.exception.BizException.class,
                () -> service().advance(1L, ArchiveLifecycleService.SHELVED, "未审批入柜"));
        assertEquals(ArchiveLifecycleService.ARCHIVING, archive.getLifecycleStage());
    }

    @Test
    void archivingRejectsPaperVolumeWithUnsealedFascicles() {
        OpArchive archive = archive(ArchiveLifecycleService.SORTED, "PAPER");
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        // 第 1 次查分册总数=2，第 2 次查已封册数=0
        when(fascicleMapper.selectCount(any())).thenReturn(2L, 0L);

        assertThrows(com.fssc.archive.common.exception.BizException.class,
                () -> service().advance(1L, ArchiveLifecycleService.ARCHIVING, "提交归档审批"));
        assertEquals(ArchiveLifecycleService.SORTED, archive.getLifecycleStage());
    }

    private ArchiveLifecycleService service() {
        return new ArchiveLifecycleService(archiveMapper, submissionMapper, fascicleMapper,
                handoverMapper, policyCheckMapper, accessLogMapper, carrierService);
    }

    private static OpArchive archive(String stage, String carrierType) {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setLifecycleStage(stage);
        archive.setArchiveStatus("ARCHIVED");
        archive.setCarrierType(carrierType);
        return archive;
    }

    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArSubmissionMapper submissionMapper = mock(ArSubmissionMapper.class);
    private final ArFascicleMapper fascicleMapper = mock(ArFascicleMapper.class);
    private final ArHandoverMapper handoverMapper = mock(ArHandoverMapper.class);
    private final ArPolicyCheckMapper policyCheckMapper = mock(ArPolicyCheckMapper.class);
    private final ArchiveAccessLogMapper accessLogMapper = mock(ArchiveAccessLogMapper.class);
    private final ArchiveCarrierService carrierService = mock(ArchiveCarrierService.class);
}
