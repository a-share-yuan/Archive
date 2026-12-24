package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fssc.archive.document.entity.ArArchiveSearch;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArArchiveSearchMapper;
import com.fssc.archive.evidence.entity.ArEvidencePackage;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;

class ArchiveSearchIndexServiceTest {

    private final ArArchiveSearchMapper searchMapper = mock(ArArchiveSearchMapper.class);
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class);
    private final ArchiveSearchIndexService service = new ArchiveSearchIndexService(searchMapper,
            mock(com.fssc.archive.document.mapper.OpArchiveMapper.class),
            mock(com.fssc.archive.document.mapper.OpArchiveItemMapper.class),
            mock(com.fssc.archive.document.mapper.ArchiveAttachmentMapper.class),
            mock(com.fssc.archive.rule.mapper.ArArchiveMetadataMapper.class), accounting);

    @BeforeEach
    void setTenant() {
        TenantContext.set(7L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void itemIndexingIncludesRemoteFileName() {
        OpArchiveItem item = new OpArchiveItem();
        item.setId(11L);
        item.setArchiveId(8L);
        item.setTitle("增值税专用发票");
        item.setVoucherNo("记-001");
        item.setFileIds("101,102");
        SysFile file = new SysFile();
        file.setId(101L);
        file.setFileName("电子发票凭证.pdf");
        when(accounting.listFiles(7L, List.of(101L, 102L))).thenReturn(List.of(file));

        service.indexItem(item);

        ArgumentCaptor<ArArchiveSearch> rows = ArgumentCaptor.forClass(ArArchiveSearch.class);
        verify(searchMapper, org.mockito.Mockito.times(2)).insert(rows.capture());
        assertEquals("ITEM", rows.getAllValues().get(0).getSourceType());
        assertTrue(rows.getAllValues().get(0).getSearchText().contains("增值税专用发票"));
        assertEquals("REMOTE_FILE", rows.getAllValues().get(1).getSourceType());
        assertEquals(101L, rows.getAllValues().get(1).getSourceId());
        assertEquals(7L, rows.getAllValues().get(1).getTenantId());
    }

    @Test
    void remoteFileLookupFailureStillIndexesItemText() {
        OpArchiveItem item = new OpArchiveItem();
        item.setId(11L);
        item.setArchiveId(8L);
        item.setTitle("合同");
        item.setFileIds("101");
        when(accounting.listFiles(7L, List.of(101L))).thenThrow(new IllegalStateException("offline"));

        service.indexItem(item);

        ArgumentCaptor<ArArchiveSearch> rows = ArgumentCaptor.forClass(ArArchiveSearch.class);
        verify(searchMapper).insert(rows.capture());
        assertEquals("合同", rows.getValue().getSearchText());
    }

    @Test
    void evidenceManifestIsIndexedForEveryRelatedArchive() {
        ArEvidencePackage pkg = new ArEvidencePackage();
        pkg.setId(9L);
        pkg.setPackageName("审计取证包");

        service.indexEvidence(pkg, Set.of(8L, 12L), "目录 发票号=INV-1", "{\"declaredName\":\"合同.pdf\"}");

        ArgumentCaptor<ArArchiveSearch> rows = ArgumentCaptor.forClass(ArArchiveSearch.class);
        verify(searchMapper, org.mockito.Mockito.times(2)).insert(rows.capture());
        assertEquals(Set.of(8L, 12L), Set.of(rows.getAllValues().get(0).getArchiveId(),
                rows.getAllValues().get(1).getArchiveId()));
        assertTrue(rows.getAllValues().get(0).getSearchText().contains("INV-1"));
        assertTrue(rows.getAllValues().get(0).getSearchText().contains("合同.pdf"));
    }
}
