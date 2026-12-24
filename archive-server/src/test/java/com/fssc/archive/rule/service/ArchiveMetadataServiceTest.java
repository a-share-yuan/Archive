package com.fssc.archive.rule.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveSearchIndexService;
import com.fssc.archive.framework.org.OrgGuard;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.rule.entity.ArArchiveMetadata;
import com.fssc.archive.rule.entity.ArMetadataTemplate;
import com.fssc.archive.rule.mapper.ArArchiveMetadataMapper;
import com.fssc.archive.rule.mapper.ArMetadataTemplateMapper;

class ArchiveMetadataServiceTest {

    @BeforeAll
    static void initTableInfo() {
        initTableInfo(ArMetadataTemplateMapper.class, ArMetadataTemplate.class);
        initTableInfo(ArArchiveMetadataMapper.class, ArArchiveMetadata.class);
        initTableInfo(OpArchiveMapper.class, OpArchive.class);
    }

    private static void initTableInfo(Class<?> mapperType, Class<?> entityType) {
        org.apache.ibatis.builder.MapperBuilderAssistant assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        assistant.setCurrentNamespace(mapperType.getName());
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, entityType);
    }

    @BeforeEach
    void setTenant() { TenantContext.set(999999L); }

    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    @Test
    void materializesTemplateFieldsForNewArchive() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        when(templateMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(template()));
        when(metadataMapper.selectList(any())).thenReturn(List.of());
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                mock(OpArchiveMapper.class), mock(OrgGuard.class), new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        service.materialize(28L, "VOUCHER");

        ArgumentCaptor<ArArchiveMetadata> captor = ArgumentCaptor.forClass(ArArchiveMetadata.class);
        verify(metadataMapper).insert(captor.capture());
        ArArchiveMetadata inserted = captor.getValue();
        assertEquals("voucherNo", inserted.getFieldCode());
        assertEquals("凭证号", inserted.getFieldName());
        assertEquals("text", inserted.getFieldType());
        assertEquals(Boolean.TRUE, inserted.getRequired());
        assertEquals(999999L, inserted.getTenantId());
    }

    @Test
    void synchronizesAddedAndRemovedTemplateFields() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        ArArchiveMetadata kept = metadata();
        ArArchiveMetadata removed = metadata();
        removed.setId(20L);
        removed.setFieldCode("oldField");
        ArMetadataTemplate changedTemplate = template(
                "[{\"code\":\"voucherNo\",\"label\":\"凭证号\",\"type\":\"text\",\"required\":true},"
                        + "{\"code\":\"newField\",\"label\":\"新字段\",\"type\":\"date\",\"required\":false}]");
        when(templateMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(changedTemplate));
        when(metadataMapper.selectList(any())).thenReturn(List.of(kept, removed));
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                mock(OpArchiveMapper.class), mock(OrgGuard.class), new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        service.materialize(28L, "VOUCHER");

        verify(metadataMapper).hardDeleteByIds(eq(999999L), eq(List.of(20L)));
        ArgumentCaptor<ArArchiveMetadata> captor = ArgumentCaptor.forClass(ArArchiveMetadata.class);
        verify(metadataMapper).insert(captor.capture());
        assertEquals("newField", captor.getValue().getFieldCode());
    }

    @Test
    void listsCurrentTemplateFieldsAndHidesRemovedValues() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OrgGuard orgGuard = mock(OrgGuard.class);
        ArArchiveMetadata stored = metadata();
        stored.setFieldValue("记-001");
        ArArchiveMetadata removed = metadata();
        removed.setFieldCode("oldField");
        when(archiveMapper.selectById(28L)).thenReturn(archive());
        ArMetadataTemplate changedTemplate = template(
                "[{\"code\":\"voucherNo\",\"label\":\"凭证号\",\"type\":\"text\",\"required\":true},"
                        + "{\"code\":\"newField\",\"label\":\"新字段\",\"type\":\"date\",\"required\":false}]");
        when(templateMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(changedTemplate));
        when(metadataMapper.selectList(any())).thenReturn(List.of(stored, removed));
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                archiveMapper, orgGuard, new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        List<ArArchiveMetadata> rows = service.listByArchive(28L);

        assertEquals(2, rows.size());
        assertEquals("voucherNo", rows.get(0).getFieldCode());
        assertEquals("记-001", rows.get(0).getFieldValue());
        assertEquals("newField", rows.get(1).getFieldCode());
        assertNull(rows.get(1).getId());
        verify(orgGuard).assertVisible(null, null);
    }

    @Test
    void rejectsMissingRequiredValue() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(archiveMapper.selectById(28L)).thenReturn(archive());
        when(templateMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(template()));
        when(metadataMapper.selectList(any())).thenReturn(List.of(metadata()));
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                archiveMapper, mock(OrgGuard.class), new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        assertThrows(BizException.class, () -> service.saveValues(28L, Map.of()));
    }

    @Test
    void savesConfiguredValue() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        ArArchiveMetadata row = metadata();
        when(archiveMapper.selectById(28L)).thenReturn(archive());
        when(templateMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(template()));
        when(metadataMapper.selectList(any())).thenReturn(List.of(row));
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                archiveMapper, mock(OrgGuard.class), new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        service.saveValues(28L, Map.of("voucherNo", "记-001"));

        assertEquals("记-001", row.getFieldValue());
        verify(metadataMapper, atLeastOnce()).updateById(row);
    }

    @Test
    void rejectsMetadataEditAfterArchiveStarts() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OpArchive archive = archive();
        archive.setArchiveStatus("ARCHIVING");
        when(archiveMapper.selectById(28L)).thenReturn(archive);
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                archiveMapper, mock(OrgGuard.class), new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        assertThrows(BizException.class, () -> service.saveValues(28L, Map.of("voucherNo", "记-001")));
    }

    @Test
    void rejectsUnknownMetadataField() {
        ArMetadataTemplateMapper templateMapper = mock(ArMetadataTemplateMapper.class);
        ArArchiveMetadataMapper metadataMapper = mock(ArArchiveMetadataMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(archiveMapper.selectById(28L)).thenReturn(archive());
        when(templateMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(template()));
        ArchiveMetadataService service = new ArchiveMetadataService(templateMapper, metadataMapper,
                archiveMapper, mock(OrgGuard.class), new ObjectMapper(),
                mock(ArchiveSearchIndexService.class));

        assertThrows(BizException.class, () -> service.saveValues(28L, Map.of("unknown", "value")));
    }

    private static Page<ArMetadataTemplate> singlePage(ArMetadataTemplate row) {
        Page<ArMetadataTemplate> page = Page.of(1, 1);
        page.setRecords(List.of(row));
        return page;
    }

    private static ArMetadataTemplate template() {
        return template("[{\"code\":\"voucherNo\",\"label\":\"凭证号\",\"type\":\"text\",\"required\":true}]");
    }

    private static ArMetadataTemplate template(String fieldsJson) {
        ArMetadataTemplate template = new ArMetadataTemplate();
        template.setId(3L);
        template.setBizType("VOUCHER");
        template.setEnabled(true);
        template.setFieldsJson(fieldsJson);
        return template;
    }

    private static OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setId(28L);
        archive.setArchiveType("VOUCHER");
        archive.setArchiveStatus("PENDING");
        return archive;
    }

    private static ArArchiveMetadata metadata() {
        ArArchiveMetadata row = new ArArchiveMetadata();
        row.setId(9L);
        row.setArchiveId(28L);
        row.setTemplateId(3L);
        row.setFieldCode("voucherNo");
        row.setFieldName("凭证号");
        row.setFieldType("text");
        row.setRequired(true);
        return row;
    }
}
