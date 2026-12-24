package com.fssc.archive.lifecycle.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.service.ArchiveAttachmentService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.sys.SysAdminService;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.lifecycle.entity.ArDestroySupervision;
import com.fssc.archive.lifecycle.mapper.ArDestroySupervisionMapper;

class ArchiveSupervisionServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ArDestroySupervisionMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, ArDestroySupervision.class);
    }

    @BeforeEach
    void setTenant() {
        TenantContext.set(1L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void planRejectsDestroyWithoutDoubleApproval() {
        ArchiveDestroyApproval approval = approval();
        approval.setApprovalStatus("PENDING");
        when(destroyMapper.selectById(50L)).thenReturn(approval);

        assertThrows(BizException.class, () -> service().plan(50L,
                List.of(7L, 8L), "SHRED", "销毁间", 2, "监销"));

        verify(supervisionMapper, never()).insert(any(ArDestroySupervision.class));
    }

    @Test
    void planRejectsDuplicateSupervisors() {
        when(destroyMapper.selectById(50L)).thenReturn(approval());

        assertThrows(BizException.class, () -> service().plan(50L,
                List.of(7L, 7L), "SHRED", "销毁间", 2, "监销"));

        verify(supervisionMapper, never()).insert(any(ArDestroySupervision.class));
    }

    @Test
    void planWritesNormalizedMethodAndLocation() {
        when(destroyMapper.selectById(50L)).thenReturn(approval());
        when(supervisionMapper.insert(any(ArDestroySupervision.class))).thenAnswer(invocation -> {
            invocation.<ArDestroySupervision>getArgument(0).setId(90L);
            return 1;
        });

        Long id = service().plan(50L, List.of(7L, 8L), " shred ", " 销毁间 ", 2, "监销");

        assertEquals(90L, id);
        ArgumentCaptor<ArDestroySupervision> captor = ArgumentCaptor.forClass(ArDestroySupervision.class);
        verify(supervisionMapper).insert(captor.capture());
        assertEquals("SHRED", captor.getValue().getDestroyMethod());
        assertEquals("销毁间", captor.getValue().getDestroyLocation());
        assertEquals("[7,8]", captor.getValue().getSupervisorIds());
    }

    @Test
    void receiptRejectsCountMismatch() {
        ArDestroySupervision row = supervision();
        when(supervisionMapper.selectById(90L)).thenReturn(row);
        when(destroyMapper.selectById(50L)).thenReturn(approval());

        assertThrows(BizException.class, () -> service().receipt(90L, "HS-001", 3, 91L, null));

        verify(supervisionMapper, never()).updateById(any(ArDestroySupervision.class));
    }

    @Test
    void receiptRequiresFile() {
        ArDestroySupervision row = supervision();
        when(supervisionMapper.selectById(90L)).thenReturn(row);
        when(destroyMapper.selectById(50L)).thenReturn(approval());

        assertThrows(BizException.class, () -> service().receipt(90L, "HS-001", 2, null, null));

        verify(supervisionMapper, never()).updateById(any(ArDestroySupervision.class));
    }

    @Test
    void receiptReadyRequiresMatchingActualCountAndFile() {
        ArDestroySupervision row = supervision();
        row.setReceiptNo("HS-001");
        row.setReceiptFileId(91L);
        row.setActualCount(2);
        when(supervisionMapper.selectList(any())).thenReturn(List.of(row));

        assertTrue(service().isReceiptComplete(50L));

        row.setActualCount(null);
        assertFalse(service().isReceiptComplete(50L));
    }

    @Test
    void receiptFilesResolveSelectedFileWithinDestroyScope() {
        receiptCatalog();

        var page = service().receiptFilesPage(50L, 1, 20, null, List.of(91L));

        assertEquals(1L, page.getTotal());
        assertEquals(91L, page.getList().get(0).get("fileId"));
        assertEquals("销毁回执.pdf", page.getList().get(0).get("fileName"));
    }

    @Test
    void receiptFilesRejectFileOutsideDestroyScope() {
        receiptCatalog();

        var page = service().receiptFilesPage(50L, 1, 20, null, List.of(999L));

        assertEquals(0L, page.getTotal());
        assertTrue(page.getList().isEmpty());
    }

    @Test
    void receiptFilesIncludeLocalAttachmentWithinDestroyScope() {
        receiptCatalog();
        localAttachment();

        var page = service().receiptFilesPage(50L, 1, 20, "本机", null);

        assertEquals(1L, page.getTotal());
        assertEquals(-17L, page.getList().get(0).get("fileId"));
        assertEquals("本机销毁回执.pdf", page.getList().get(0).get("fileName"));
        assertEquals("local:17", page.getList().get(0).get("fileRef"));
        assertEquals("LOCAL", page.getList().get(0).get("fileSource"));

        var byId = service().receiptFilesPage(50L, 1, 20, null, List.of(-17L));
        assertEquals(1L, byId.getTotal());
    }

    @Test
    void receiptAcceptsLocalAttachmentWithinDestroyScope() {
        receiptCatalog();
        localAttachment();
        when(supervisionMapper.selectById(90L)).thenReturn(supervision());

        assertDoesNotThrow(() -> service().receipt(90L, "HS-001", 2, -17L, "本机件作回执"));

        ArgumentCaptor<ArDestroySupervision> captor = ArgumentCaptor.forClass(ArDestroySupervision.class);
        verify(supervisionMapper).updateById(captor.capture());
        assertEquals(-17L, captor.getValue().getReceiptFileId());
    }

    @Test
    void receiptRejectsLocalAttachmentOutsideDestroyScope() {
        receiptCatalog();
        localAttachment();
        when(supervisionMapper.selectById(90L)).thenReturn(supervision());

        assertThrows(BizException.class, () -> service().receipt(90L, "HS-001", 2, -999L, null));
        verify(supervisionMapper, never()).updateById(any(ArDestroySupervision.class));
    }

    @Test
    void receiptReadyAcceptsLocalAttachment() {
        ArDestroySupervision row = supervision();
        row.setReceiptNo("HS-001");
        row.setReceiptFileId(-17L);
        row.setActualCount(2);
        when(supervisionMapper.selectList(any())).thenReturn(List.of(row));

        assertTrue(service().isReceiptComplete(50L));
    }

    private void localAttachment() {
        ArchiveAttachment attachment = new ArchiveAttachment();
        attachment.setId(17L);
        attachment.setArchiveId(41L);
        attachment.setItemId(1L);
        attachment.setFileName("本机销毁回执.pdf");
        attachment.setFileSize(2048L);
        attachment.setContentHash("md5-local");
        when(attachmentService.listByArchive(41L)).thenReturn(List.of(attachment));
        when(attachmentService.getById(17L)).thenReturn(attachment);
    }

    private void receiptCatalog() {
        ArchiveDestroyApproval approval = approval();
        approval.setArchiveIds("[41]");
        when(destroyMapper.selectById(50L)).thenReturn(approval);
        OpArchive archive = new OpArchive();
        archive.setId(41L);
        archive.setArchiveNo("AR-2026-001");
        archive.setTitle("2026 年会计档案");
        when(archiveService.getById(41L)).thenReturn(archive);
        OpArchiveItem item = new OpArchiveItem();
        item.setSeqNo(1);
        item.setFileIds("91,92");
        when(archiveService.listVolumeItems(41L)).thenReturn(List.of(item));
        SysFile file = new SysFile();
        file.setId(91L);
        file.setFileName("销毁回执.pdf");
        when(accounting.listFiles(any(), anyList())).thenReturn(List.of(file));
    }

    private ArchiveSupervisionService service() {
        return new ArchiveSupervisionService(supervisionMapper, destroyMapper, archiveService,
                attachmentService, accounting, sysAdminService, new ObjectMapper());
    }

    private static ArchiveDestroyApproval approval() {
        ArchiveDestroyApproval approval = new ArchiveDestroyApproval();
        approval.setId(50L);
        approval.setApprovalStatus("APPROVED");
        approval.setApproverId(7L);
        approval.setSecondApproverId(8L);
        return approval;
    }

    private static ArDestroySupervision supervision() {
        ArDestroySupervision row = new ArDestroySupervision();
        row.setId(90L);
        row.setDestroyId(50L);
        row.setPlannedCount(2);
        return row;
    }

    private final ArDestroySupervisionMapper supervisionMapper = mock(ArDestroySupervisionMapper.class);
    private final ArchiveDestroyApprovalMapper destroyMapper = mock(ArchiveDestroyApprovalMapper.class);
    private final ArchiveService archiveService = mock(ArchiveService.class);
    private final ArchiveAttachmentService attachmentService = mock(ArchiveAttachmentService.class);
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class);
    private final SysAdminService sysAdminService = mock(SysAdminService.class);
}
