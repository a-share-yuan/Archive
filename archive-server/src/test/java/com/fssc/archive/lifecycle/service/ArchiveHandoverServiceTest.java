package com.fssc.archive.lifecycle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.sys.SysAdminService;

class ArchiveHandoverServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ArHandoverMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, ArHandover.class);
    }

    @Test
    void checkoutWritesCompleteHandoverAndBorrowedMovement() {
        OpArchive archive = archive(ArchiveLifecycleService.SHELVED);
        ArchiveAccessLog request = accessRequest();
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(accessLogMapper.selectById(30L)).thenReturn(request);
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(boxingService.shelfCodeOf(1L)).thenReturn("A-03-02-15");
        when(handoverMapper.insert(any(ArHandover.class))).thenAnswer(invocation -> {
            invocation.<ArHandover>getArgument(0).setId(101L);
            return 1;
        });
        LocalDateTime before = LocalDateTime.now();

        Long id = service().checkout(1L, 30L, "财务共享中心", 7L, 15, "现场核对");

        assertEquals(101L, id);
        ArgumentCaptor<ArHandover> captor = ArgumentCaptor.forClass(ArHandover.class);
        verify(handoverMapper).insert(captor.capture());
        ArHandover handover = captor.getValue();
        assertEquals("BORROW", handover.getAction());
        assertEquals("APPROVED", handover.getStatus());
        assertEquals(10L, handover.getBoxId());
        assertEquals("A-03-02-15", handover.getShelfCode());
        assertEquals("财务共享中心", handover.getToParty());
        assertEquals(7L, handover.getCustodianId());
        assertEquals(30L, handover.getAccessLogId());
        assertNotNull(handover.getActualAt());
        assertFalse(handover.getActualAt().isBefore(before));
        assertTrue(handover.getItemList().contains("AR-2026-001"));
        assertNotNull(handover.getDueAt());
        assertTrue(handover.getDueAt().isAfter(handover.getActualAt()));
        assertEquals(101L, archive.getLastHandoverId());
        assertEquals(101L, request.getHandoverId());
        assertNotNull(request.getAccessedAt());
        verify(boxingService).recordBorrowed(1L, 10L, "A-03-02-15");
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.IN_USE,
                "实物借出 交接单=" + handover.getHandoverNo());
    }

    @Test
    void checkoutRejectsOutstandingBorrow() {
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveLifecycleService.SHELVED));
        when(handoverMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service().checkout(1L, 30L, "接收方", 7L, 15, null));

        verify(handoverMapper, never()).insert(any(ArHandover.class));
        verify(boxingService, never()).recordBorrowed(any(), any(), any());
    }

    @Test
    void checkoutRejectsReusedPhysicalRequest() {
        ArchiveAccessLog request = accessRequest();
        request.setHandoverId(99L);
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveLifecycleService.SHELVED));
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(accessLogMapper.selectById(30L)).thenReturn(request);

        assertThrows(BizException.class, () -> service().checkout(1L, 30L, "接收方", 7L, 15, null));

        verify(handoverMapper, never()).insert(any(ArHandover.class));
    }

    @Test
    void checkoutRejectsMissingAccessRequest() {
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveLifecycleService.SHELVED));
        when(handoverMapper.selectCount(any())).thenReturn(0L);

        BizException ex = assertThrows(BizException.class,
                () -> service().checkout(1L, null, "接收方", 7L, 15, null));

        assertTrue(ex.getMessage().contains("调阅申请"));
        verify(handoverMapper, never()).insert(any(ArHandover.class));
    }

    @Test
    void checkoutRejectsElectronicBeforeStageCheck() {
        OpArchive electronic = archive(ArchiveLifecycleService.ARCHIVING);
        electronic.setCarrierType("ELECTRONIC");
        when(archiveMapper.selectById(1L)).thenReturn(electronic);

        BizException ex = assertThrows(BizException.class,
                () -> service().checkout(1L, 30L, "接收方", 7L, 15, null));

        // 电子卷即便阶段不满足，也应先给“无需实物借阅”的结论，而不是让人等入柜
        assertTrue(ex.getMessage().contains("无需实物借阅"));
        verify(handoverMapper, never()).insert(any(ArHandover.class));
    }

    @Test
    void returnPreservesBorrowTimeAndRecordsReturnMovement() {
        ArHandover borrow = borrow();
        OpArchive archive = archive(ArchiveLifecycleService.IN_USE);
        ArchiveAccessLog request = accessRequest();
        when(handoverMapper.selectById(10L)).thenReturn(borrow);
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(accessLogMapper.selectById(30L)).thenReturn(request);
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(handoverMapper.insert(any(ArHandover.class))).thenAnswer(invocation -> {
            invocation.<ArHandover>getArgument(0).setId(102L);
            return 1;
        });
        LocalDateTime borrowedAt = borrow.getActualAt();
        LocalDateTime before = LocalDateTime.now();

        service().returnArchive(10L, "INTACT", "完好归还", null);

        ArgumentCaptor<ArHandover> captor = ArgumentCaptor.forClass(ArHandover.class);
        verify(handoverMapper).insert(captor.capture());
        ArHandover returned = captor.getValue();
        assertEquals("RETURN", returned.getAction());
        assertEquals("COMPLETED", returned.getStatus());
        assertEquals("INTACT", returned.getConditionCheck());
        assertEquals(borrow.getItemList(), returned.getItemList());
        assertEquals("A-03-02-15", returned.getShelfCode());
        assertNotNull(returned.getActualAt());
        assertFalse(returned.getActualAt().isBefore(before));
        assertEquals(borrowedAt, borrow.getActualAt());
        assertEquals("COMPLETED", borrow.getStatus());
        assertEquals(102L, archive.getLastHandoverId());
        assertEquals(102L, request.getHandoverId());
        verify(boxingService).recordReturned(1L, 10L, "A-03-02-15");
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.SHELVED,
                "实物归还 交接单=" + returned.getHandoverNo() + " 状况=INTACT");
    }

    @Test
    void returnRejectsDamageWithoutRemark() {
        when(handoverMapper.selectById(10L)).thenReturn(borrow());

        assertThrows(BizException.class, () -> service().returnArchive(10L, "DAMAGED", " ", null));

        verify(handoverMapper, never()).insert(any(ArHandover.class));
        verify(boxingService, never()).recordReturned(any(), any(), any());
    }

    @Test
    void transferRecordsReboundBoxAndCompleteItemList() {
        OpArchive archive = archive(ArchiveLifecycleService.SHELVED);
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(boxingService.shelfCodeOf(1L)).thenReturn("B-02-01-08");
        when(handoverMapper.insert(any(ArHandover.class))).thenAnswer(invocation -> {
            invocation.<ArHandover>getArgument(0).setId(103L);
            return 1;
        });
        doAnswer(invocation -> null).when(boxingService).bindToBox(1L, 20L);

        Long id = service().transfer(1L, "档案室", "分公司档案室", 20L, "移库");

        assertEquals(103L, id);
        ArgumentCaptor<ArHandover> captor = ArgumentCaptor.forClass(ArHandover.class);
        verify(handoverMapper).insert(captor.capture());
        ArHandover handover = captor.getValue();
        assertEquals("TRANSFER", handover.getAction());
        assertEquals(20L, handover.getBoxId());
        assertEquals("B-02-01-08", handover.getShelfCode());
        assertEquals("COMPLETED", handover.getStatus());
        assertTrue(handover.getItemList().contains("AR-2026-001"));
        assertEquals(103L, archive.getLastHandoverId());
    }

    @Test
    void transferRejectsElectronicArchiveAndBlankParties() {
        OpArchive electronic = archive(ArchiveLifecycleService.SHELVED);
        electronic.setCarrierType("ELECTRONIC");
        when(archiveMapper.selectById(1L)).thenReturn(electronic);

        assertThrows(BizException.class,
                () -> service().transfer(1L, "档案室", "接收方", 20L, null));
        when(archiveMapper.selectById(1L)).thenReturn(archive(ArchiveLifecycleService.SHELVED));
        assertThrows(BizException.class,
                () -> service().transfer(1L, " ", "接收方", 20L, null));

        verify(boxingService, never()).bindToBox(any(), any());
        verify(handoverMapper, never()).insert(any(ArHandover.class));
    }

    @Test
    void outstandingIncludesOverdueStatus() {
        when(handoverMapper.selectCount(any())).thenReturn(1L);

        assertTrue(service().hasOutstanding(1L));

        ArgumentCaptor<Wrapper<ArHandover>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(handoverMapper).selectCount(captor.capture());
        AbstractWrapper<?, ?, ?> query = (AbstractWrapper<?, ?, ?>) captor.getValue();
        String sql = query.getSqlSegment();
        assertTrue(sql.contains("status"));
        assertTrue(query.getParamNameValuePairs().containsValue("OVERDUE"));
    }

    private ArchiveHandoverService service() {
        return new ArchiveHandoverService(handoverMapper, archiveMapper, accessLogMapper,
                lifecycleService, boxingService, boxMapper, sysAdminService, new ObjectMapper());
    }

    private static OpArchive archive(String stage) {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setCarrierType("PAPER");
        archive.setBoxId(10L);
        archive.setLifecycleStage(stage);
        return archive;
    }

    private static ArchiveAccessLog accessRequest() {
        ArchiveAccessLog request = new ArchiveAccessLog();
        request.setId(30L);
        request.setArchiveId(1L);
        request.setApprovalStatus("APPROVED");
        request.setAccessMedium("PHYSICAL");
        return request;
    }

    private static ArHandover borrow() {
        ArHandover borrow = new ArHandover();
        borrow.setId(10L);
        borrow.setHandoverNo("HO202600001");
        borrow.setArchiveId(1L);
        borrow.setAccessLogId(30L);
        borrow.setAction("BORROW");
        borrow.setBoxId(10L);
        borrow.setShelfCode("A-03-02-15");
        borrow.setFromParty("档案室");
        borrow.setToParty("接收方");
        borrow.setCustodianId(7L);
        borrow.setItemList("[{\"archiveId\":1,\"archiveNo\":\"AR-2026-001\"}]");
        borrow.setDueAt(LocalDateTime.now().minusDays(1));
        borrow.setActualAt(LocalDateTime.now().minusDays(10));
        borrow.setStatus("OVERDUE");
        return borrow;
    }

    private final ArHandoverMapper handoverMapper = mock(ArHandoverMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArchiveAccessLogMapper accessLogMapper = mock(ArchiveAccessLogMapper.class);
    private final ArchiveLifecycleService lifecycleService = mock(ArchiveLifecycleService.class);
    private final ArchiveBoxingService boxingService = mock(ArchiveBoxingService.class);
    private final ArArchiveBoxMapper boxMapper = mock(ArArchiveBoxMapper.class);
    private final SysAdminService sysAdminService = mock(SysAdminService.class);
}
