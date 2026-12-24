package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.dto.ManualArchiveRequest;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.facade.BillFacade;
import com.fssc.archive.framework.org.OrgGuard;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.lifecycle.service.ArchiveBoxingService;
import com.fssc.archive.shelf.service.ShelfService;

class ArchiveManualServiceTest {

    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class);

    @BeforeEach
    void setUp() {
        TenantContext.set(1L);
        when(accounting.nextNumber(1L, "ARCHIVE")).thenReturn("AR-2026-001");
        when(archiveMapper.insert(any(OpArchive.class))).thenAnswer(invocation -> {
            invocation.<OpArchive>getArgument(0).setId(10L);
            return 1;
        });
        when(itemMapper.insert(any(OpArchiveItem.class))).thenAnswer(invocation -> {
            invocation.<OpArchiveItem>getArgument(0).setId(20L + invocation.<OpArchiveItem>getArgument(0).getSeqNo().longValue());
            return 1;
        });
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void paperVolumeStoresContinuousPagesAndNoExternalSource() {
        ManualArchiveRequest request = request("PAPER",
                item("采购合同", 1, 3),
                item("验收报告", 4, 2));

        OpArchive archive = service().createManualArchive(request);

        assertEquals("PENDING", archive.getArchiveStatus());
        assertEquals(0L, archive.getRefId());
        assertNull(archive.getBillId());
        ArgumentCaptor<OpArchiveItem> captor = ArgumentCaptor.forClass(OpArchiveItem.class);
        verify(itemMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertEquals(List.of(1, 4), captor.getAllValues().stream().map(OpArchiveItem::getPageFrom).toList());
        assertEquals(List.of("MANUAL", "MANUAL"),
                captor.getAllValues().stream().map(OpArchiveItem::getBillType).toList());
        assertEquals(List.of(10L, 10L), captor.getAllValues().stream().map(OpArchiveItem::getArchiveId).toList());
    }

    @Test
    void discontinuousPaperPagesAreRejectedBeforeWriting() {
        ManualArchiveRequest request = request("PAPER",
                item("采购合同", 1, 3),
                item("验收报告", 5, 2));

        assertThrows(BizException.class, () -> service().createManualArchive(request));

        verify(archiveMapper, never()).insert(any(OpArchive.class));
        verify(itemMapper, never()).insert(any(OpArchiveItem.class));
    }

    @Test
    void electronicVolumeRejectsPagesAndStoresNoPageNumbers() {
        ManualArchiveRequest invalid = request("ELECTRONIC", item("验收报告", 1, 2));
        assertThrows(BizException.class, () -> service().createManualArchive(invalid));
        verify(archiveMapper, never()).insert(any(OpArchive.class));

        OpArchive archive = service().createManualArchive(
                request("ELECTRONIC", item("验收报告", null, null)));
        ArgumentCaptor<OpArchiveItem> captor = ArgumentCaptor.forClass(OpArchiveItem.class);
        verify(itemMapper).insert(captor.capture());
        assertNull(captor.getValue().getPageFrom());
        assertNull(captor.getValue().getPageCount());
        assertEquals("ELECTRONIC_ONLY", archive.getPolicyMode());
    }

    private ArchiveService service() {
        return new ArchiveService(archiveMapper, itemMapper,
                mock(com.fssc.archive.document.mapper.ArchiveApprovalMapper.class),
                new ArchiveApprovalMode(),
                mock(ArchiveIntegrityService.class),
                accounting, mock(OrgGuard.class), mock(ShelfService.class),
                mock(ArchiveBoxingService.class),
                mock(com.fssc.archive.lifecycle.service.ArchiveCarrierService.class),
                mock(com.fssc.archive.lifecycle.service.ArchiveLifecycleService.class), mock(BillFacade.class),
                List.of(), mock(AccountingSystemPort.class),
                mock(com.fssc.archive.fournature.service.FourNatureCheckService.class),
                mock(ArchiveSearchIndexService.class), new ArchiveDatabaseDialect("mysql"),
                mock(com.fssc.archive.rule.service.ArchiveNoService.class),
                mock(com.fssc.archive.rule.service.ArchiveMetadataService.class),
                mock(com.fssc.archive.inbound.service.VoucherGovernanceService.class),
                mock(com.fssc.archive.auth.ArchiveTypeService.class),
                mock(com.fssc.archive.security.service.ArchiveSecurityLevelService.class));
    }

    private static ManualArchiveRequest request(String carrier, ManualArchiveRequest.ManualItem... items) {
        return new ManualArchiveRequest("2026年度自行登记档案", "CONTRACT", carrier,
                2026, "2026-11", 30, "一号库房", null, "手动登记", List.of(items));
    }

    private static ManualArchiveRequest.ManualItem item(String title, Integer pageFrom, Integer pageCount) {
        return new ManualArchiveRequest.ManualItem(title, null, null, LocalDate.of(2026, 11, 1),
                pageFrom, pageCount, null);
    }
}
