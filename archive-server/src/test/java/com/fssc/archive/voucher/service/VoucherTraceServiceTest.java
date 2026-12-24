package com.fssc.archive.voucher.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.service.StandardVoucherService;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.VoucherBrief;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.voucher.dto.VoucherTraceVO;

class VoucherTraceServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(OpArchiveItemMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, OpArchiveItem.class);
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
    void voucherNoFallsBackToArchiveItemAndReturnsCompleteLocation() {
        AccountingSystemPort accounting = mock(AccountingSystemPort.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
        ShelfService shelfService = mock(ShelfService.class);
        StandardVoucherService standardVoucherService = mock(StandardVoucherService.class);
        VoucherBrief brief = new VoucherBrief(9001L, "VCH-2026-001", "2026-11-01",
                "2026-11", 1L, null, BigDecimal.ONE);
        OpArchive archive = archive();
        OpArchiveItem hit = item(11L, "VCH-2026-001");
        OpArchiveItem archivedItem = item(12L, "VCH-2026-001");

        when(accounting.findVoucherByNo(1L, brief.voucherNo())).thenReturn(brief);
        when(accounting.listVoucherAttachments(1L, brief.voucherId())).thenReturn(List.of());
        when(archiveMapper.selectList(any()))
                .thenReturn(List.of(), List.of(), List.of(archive));
        when(itemMapper.selectList(any()))
                .thenReturn(List.of(hit), List.of(archivedItem));
        doAnswer(invocation -> {
            archive.setBoxNo("BX-2026-012");
            archive.setShelfId(20L);
            archive.setShelfCode("B-09-09-09");
            archive.setAreaName("异地库房");
            archive.setRowNo(9);
            archive.setColNo(9);
            archive.setLayerNo(9);
            return null;
        }).when(shelfService).fillArchiveLocations(any());
        VoucherTraceService service = new VoucherTraceService(
                accounting, archiveMapper, itemMapper, shelfService, standardVoucherService,
                mock(com.fssc.archive.document.service.ArchiveLocalFileService.class),
                mock(com.fssc.archive.security.service.ArchiveSecurityLevelService.class));

        VoucherTraceVO result = service.traceByVoucherNo(brief.voucherNo());
        VoucherTraceVO.ArchiveInfoVO info = result.getArchive();

        assertTrue(result.getArchived());
        assertEquals(archive.getId(), info.getArchiveId());
        assertEquals("BX-2026-012", info.getBoxNo());
        assertEquals("B-09-09-09", info.getShelfCode());
        assertEquals("异地库房", info.getAreaName());
        assertEquals(9, info.getRowNo());
        assertEquals(9, info.getColNo());
        assertEquals(9, info.getLayerNo());
        assertEquals("财务办公室资料柜", info.getPaperLocation());
    }

    /**
     * 真实 FSSC 环境（integration=http）下，手工录入卷的业务编号不在会计凭证表里。
     * 会计查不到时必须按业务编号回退到本地卷，返回真实档案 + 负凭证号（供取证包回填），
     * 且凭证层字段如实留空、不编造凭证号。
     */
    @Test
    void voucherNoNotFoundInAccountingFallsBackToLocalArchiveByBizNo() {
        AccountingSystemPort accounting = mock(AccountingSystemPort.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
        ShelfService shelfService = mock(ShelfService.class);
        StandardVoucherService standardVoucherService = mock(StandardVoucherService.class);

        OpArchive archive = archive();
        archive.setRefNo("S-P2-B1");
        OpArchiveItem hit = item(11L, null);
        hit.setBillNo("S-P2-B1");

        // 会计系统查不到该业务编号
        when(accounting.findVoucherByNo(1L, "S-P2-B1")).thenReturn(null);
        // 卷级 ref_no 命中（ArchiveDatabaseDialect.selectFirst 底层走 selectPage）
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<OpArchive> page =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 1);
        page.setRecords(List.of(archive));
        when(archiveMapper.selectPage(any(), any())).thenReturn(page);
        when(itemMapper.selectList(any())).thenReturn(List.of(hit));

        VoucherTraceService service = new VoucherTraceService(
                accounting, archiveMapper, itemMapper, shelfService, standardVoucherService,
                mock(com.fssc.archive.document.service.ArchiveLocalFileService.class),
                mock(com.fssc.archive.security.service.ArchiveSecurityLevelService.class));

        VoucherTraceVO result = service.traceByVoucherNo("S-P2-B1");

        assertEquals(true, result.getArchived());
        assertEquals("S-P2-B1", result.getVoucherNo());
        assertEquals(Long.valueOf(-301L), result.getVoucherId()); // 合成负 ID = -archiveId
        assertEquals(archive.getId(), result.getArchive().getArchiveId());
        assertEquals(null, result.getAmount());      // 不编造金额
        assertEquals(null, result.getVoucherDate()); // 不编造日期

        // 取证包用负 ID 回填：走 traceByVoucherId 按 archiveId 直查
        when(archiveMapper.selectById(301L)).thenReturn(archive);
        VoucherTraceVO byId = service.traceByVoucherId(-301L);
        assertEquals("S-P2-B1", byId.getVoucherNo());
        assertEquals(archive.getId(), byId.getArchive().getArchiveId());
    }

    private static OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setId(301L);
        archive.setArchiveNo("AR-2026-001");
        archive.setArchiveStatus("ARCHIVED");
        archive.setCarrierType("PAPER");
        archive.setBoxId(212L);
        archive.setPaperLocation("财务办公室资料柜");
        return archive;
    }

    private static OpArchiveItem item(Long id, String voucherNo) {
        OpArchiveItem item = new OpArchiveItem();
        item.setId(id);
        item.setArchiveId(301L);
        item.setVoucherNo(voucherNo);
        return item;
    }
}
