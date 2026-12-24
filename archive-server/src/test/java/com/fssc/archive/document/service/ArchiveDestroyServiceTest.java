package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.ArArchiveAppraisal;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.mapper.ArArchiveAppraisalMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.lifecycle.service.ArchiveLifecycleService;
import com.fssc.archive.lifecycle.service.ArchiveSupervisionService;
import com.fssc.archive.sys.SysAdminService;

class ArchiveDestroyServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ArHandoverMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, ArHandover.class);
    }

    @BeforeEach
    void setContext() {
        TenantContext.set(1L);
        LoginUser user = new LoginUser();
        user.setUserId(7L);
        UserContext.set(user);
    }

    @AfterEach
    void clearContext() {
        UserContext.clear();
        TenantContext.clear();
    }

    @Test
    void createRejectsArchiveBeforeDestroyDate() {
        OpArchive archive = archive();
        archive.setDestroyDate(LocalDate.now().plusDays(1));
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(BizException.class, () -> service().createDestroyRequest(
                List.of(1L), "保管期届满", 7L));

        verify(approvalMapper, never()).insert(any(ArchiveDestroyApproval.class));
        verify(lifecycleService, never()).advance(any(), any(), any());
    }

    @Test
    void createMovesExpiredArchiveToDisposing() {
        OpArchive expired = archive();
        expired.setLifecycleStage(ArchiveLifecycleService.SHELVED);
        when(archiveMapper.selectOne(any())).thenReturn(expired);
        when(archiveMapper.selectById(1L)).thenReturn(expired);
        when(appraisalMapper.selectPage(any(Page.class), any()))
                .thenReturn(singlePage(appraisal("DESTROY")));
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(accountingNo.nextNumber(any(), any())).thenReturn("DESTROY-2026-001");
        when(approvalMapper.insert(any(ArchiveDestroyApproval.class))).thenAnswer(invocation -> {
            invocation.<ArchiveDestroyApproval>getArgument(0).setId(50L);
            return 1;
        });

        Long id = service().createDestroyRequest(List.of(1L), "保管期届满", 7L);

        assertEquals(50L, id);
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.DISPOSING,
                "发起销毁申请 DESTROY-2026-001");
        verify(accounting).startFlow(any(), any(), any(), any(), any());
    }

    @Test
    void createRejectsArchiveNotShelvedWithBusinessHint() {
        OpArchive submitted = archive();
        submitted.setLifecycleStage(ArchiveLifecycleService.SUBMITTED);
        when(archiveMapper.selectOne(any())).thenReturn(submitted);
        when(archiveMapper.selectById(1L)).thenReturn(submitted);
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(appraisalMapper.selectPage(any(Page.class), any()))
                .thenReturn(singlePage(appraisal("DESTROY")));

        BizException ex = assertThrows(BizException.class,
                () -> service().createDestroyRequest(List.of(1L), "保管期届满", 7L));

        // 业务人员应看到“先完成归档入柜”，而不是“非法阶段跃迁 SUBMITTED → DISPOSING”
        assertTrue(ex.getMessage().contains("归档入柜"));
        verify(approvalMapper, never()).insert(any(ArchiveDestroyApproval.class));
        verify(lifecycleService, never()).advance(any(), any(), any());
    }

    @Test
    void rejectRequiresReasonAndPersistsIt() {
        ArchiveDestroyApproval approval = approval();
        approval.setApprovalStatus("PENDING");
        when(approvalMapper.selectById(50L)).thenReturn(approval);

        assertThrows(BizException.class, () -> service().approveDestroy(50L, 9L, false, " "));
        verify(approvalMapper, never()).updateById(any(ArchiveDestroyApproval.class));

        service().approveDestroy(50L, 9L, false, "监销方案未落实，退回补充");

        ArgumentCaptor<ArchiveDestroyApproval> captor = ArgumentCaptor.forClass(ArchiveDestroyApproval.class);
        verify(approvalMapper).updateById(captor.capture());
        assertEquals("REJECTED", captor.getValue().getApprovalStatus());
        assertEquals("监销方案未落实，退回补充", captor.getValue().getRejectReason());
    }

    @Test
    void rejectRestoresDisposingArchiveToShelved() {
        ArchiveDestroyApproval approval = approval();
        approval.setApprovalStatus("PENDING");
        approval.setApproverId(null);
        when(approvalMapper.selectById(50L)).thenReturn(approval);
        OpArchive archive = archive();   // lifecycleStage = DISPOSING
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        service().approveDestroy(50L, 9L, false, "监销方案未落实，退回补充");

        verify(lifecycleService).advance(1L, ArchiveLifecycleService.SHELVED,
                "销毁申请驳回 " + approval.getDestroyCode());
    }

    @Test
    void applicantCannotApproveOwnDestroyRequest() {
        ArchiveDestroyApproval approval = approval();
        approval.setApprovalStatus("PENDING");
        approval.setApproverId(null);
        approval.setApplicantId(7L);
        when(approvalMapper.selectById(50L)).thenReturn(approval);

        BizException ex = assertThrows(BizException.class,
                () -> service().approveDestroy(50L, 7L, true));

        assertTrue(ex.getMessage().contains("申请人"));
        verify(approvalMapper, never()).updateById(any(ArchiveDestroyApproval.class));
    }

    @Test
    void executeRejectsIncompleteReceiptWithoutWritingDestruction() {
        when(approvalMapper.selectById(50L)).thenReturn(approval());
        when(supervisionService.isReceiptComplete(50L)).thenReturn(false);

        assertThrows(BizException.class, () -> service().executeDestroy(50L));

        verify(approvalMapper, never()).updateById(any(ArchiveDestroyApproval.class));
        verify(archiveMapper, never()).updateById(any(OpArchive.class));
        verify(lifecycleService, never()).advance(any(), any(), any());
    }

    @Test
    void executeRechecksDestroyDate() {
        OpArchive archive = archive();
        archive.setDestroyDate(LocalDate.now().plusDays(1));
        when(approvalMapper.selectById(50L)).thenReturn(approval());
        when(supervisionService.isReceiptComplete(50L)).thenReturn(true);
        when(archiveMapper.selectOne(any())).thenReturn(archive);
        when(archiveMapper.selectById(1L)).thenReturn(archive);

        assertThrows(BizException.class, () -> service().executeDestroy(50L));

        verify(approvalMapper, never()).updateById(any(ArchiveDestroyApproval.class));
        verify(archiveMapper, never()).updateById(any(OpArchive.class));
    }

    @Test
    void executeWritesFinalStateAndKeepsApprovalRecord() {
        OpArchive archive = archive();
        when(approvalMapper.selectById(50L)).thenReturn(approval());
        when(supervisionService.isReceiptComplete(50L)).thenReturn(true);
        when(archiveMapper.selectOne(any())).thenReturn(archive);
        when(appraisalMapper.selectPage(any(Page.class), any()))
                .thenReturn(singlePage(appraisal("DESTROY")));
        when(archiveMapper.selectById(1L)).thenReturn(archive);
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(accessLogMapper.selectList(any())).thenReturn(List.of());

        service().executeDestroy(50L);

        ArgumentCaptor<OpArchive> captor = ArgumentCaptor.forClass(OpArchive.class);
        verify(archiveMapper).updateById(captor.capture());
        assertEquals("DISPOSED", captor.getValue().getArchiveStatus());
        assertEquals("DESTROYED", captor.getValue().getStatus());
        assertEquals("NOT_APPLICABLE", captor.getValue().getIntegrityStatus());
        assertNotNull(captor.getValue().getDestroyedAt());
        assertFalse(captor.getValue().getDestroyedAt().isBefore(LocalDateTime.now().minusSeconds(1)));
        verify(approvalMapper).updateById(any(ArchiveDestroyApproval.class));
        verify(approvalMapper, never()).deleteById(any());
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.DISPOSED,
                "执行销毁 DESTROY-2026-001");
    }

    @Test
    void createRejectsMissingValueAppraisal() {
        when(archiveMapper.selectOne(any())).thenReturn(archive());
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(appraisalMapper.selectPage(any(Page.class), any()))
                .thenReturn(Page.of(1, 1));

        assertThrows(BizException.class, () -> service().createDestroyRequest(
                List.of(1L), "保管期届满", 7L));

        verify(approvalMapper, never()).insert(any(ArchiveDestroyApproval.class));
        verify(lifecycleService, never()).advance(any(), any(), any());
    }

    @Test
    void approvalRejectsRetainedArchive() {
        ArchiveDestroyApproval approval = approval();
        approval.setApprovalStatus("PENDING");
        when(approvalMapper.selectById(50L)).thenReturn(approval);
        when(archiveMapper.selectOne(any())).thenReturn(archive());
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(appraisalMapper.selectPage(any(Page.class), any()))
                .thenReturn(singlePage(appraisal("RETAIN")));

        assertThrows(BizException.class, () -> service().approveDestroy(50L, 9L, true));

        verify(approvalMapper, never()).updateById(any(ArchiveDestroyApproval.class));
    }

    @Test
    void retentionExtendsExpiryAndCancelsActiveDestroyRequest() {
        OpArchive archive = archive();
        ArchiveDestroyApproval approval = approval();
        when(archiveMapper.selectOne(any())).thenReturn(archive);
        when(handoverMapper.selectCount(any())).thenReturn(0L);
        when(approvalMapper.selectList(any())).thenReturn(List.of(approval));
        when(appraisalMapper.insert(any(ArArchiveAppraisal.class))).thenAnswer(invocation -> {
            invocation.<ArArchiveAppraisal>getArgument(0).setId(60L);
            return 1;
        });
        LocalDate oldDate = archive.getDestroyDate();

        ArArchiveAppraisal saved = service().appraise(1L, "RETAIN", "仍需用于专项审计核查", 5);

        assertEquals(60L, saved.getId());
        assertEquals(oldDate.plusYears(5), archive.getDestroyDate());
        assertEquals(oldDate, saved.getOldDestroyDate());
        assertEquals(5, saved.getExtendYears());
        assertEquals(7L, saved.getOperatorId());
        assertEquals("REJECTED", approval.getApprovalStatus());
        verify(approvalMapper).updateById(approval);
        verify(lifecycleService).advance(1L, ArchiveLifecycleService.SHELVED,
                "价值研判续存 " + saved.getAppraisalNo());
    }

    @Test
    void retentionRejectsInvalidExtensionYears() {
        when(archiveMapper.selectOne(any())).thenReturn(archive());
        when(handoverMapper.selectCount(any())).thenReturn(0L);

        assertThrows(BizException.class, () -> service().appraise(1L, "RETAIN", "继续保管", 0));

        verify(appraisalMapper, never()).insert(any(ArArchiveAppraisal.class));
        verify(archiveMapper, never()).updateById(any(OpArchive.class));
    }

    private static <T> Page<T> singlePage(T row) {
        Page<T> page = Page.of(1, 1);
        page.setRecords(List.of(row));
        return page;
    }

    private static ArArchiveAppraisal appraisal(String decision) {
        ArArchiveAppraisal appraisal = new ArArchiveAppraisal();
        appraisal.setId(59L);
        appraisal.setArchiveId(1L);
        appraisal.setDecision(decision);
        return appraisal;
    }

    private ArchiveDestroyService service() {
        return new ArchiveDestroyService(approvalMapper, appraisalMapper, archiveMapper, accessLogMapper,
                handoverMapper, supervisionService, lifecycleService, new ObjectMapper(),
                accountingNo, accounting, sysAdminService);
    }

    private static ArchiveDestroyApproval approval() {
        ArchiveDestroyApproval approval = new ArchiveDestroyApproval();
        approval.setId(50L);
        approval.setDestroyCode("DESTROY-2026-001");
        approval.setArchiveIds("[1]");
        approval.setApprovalStatus("APPROVED");
        approval.setApproverId(7L);
        approval.setSecondApproverId(8L);
        return approval;
    }

    private static OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        archive.setArchiveNo("AR-2026-001");
        archive.setArchiveStatus("ARCHIVED");
        archive.setStatus("FILED");
        archive.setLifecycleStage(ArchiveLifecycleService.DISPOSING);
        archive.setDestroyDate(LocalDate.now().minusDays(1));
        return archive;
    }

    private final ArchiveDestroyApprovalMapper approvalMapper = mock(ArchiveDestroyApprovalMapper.class);
    private final ArArchiveAppraisalMapper appraisalMapper = mock(ArArchiveAppraisalMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final ArchiveAccessLogMapper accessLogMapper = mock(ArchiveAccessLogMapper.class);
    private final ArHandoverMapper handoverMapper = mock(ArHandoverMapper.class);
    private final ArchiveSupervisionService supervisionService = mock(ArchiveSupervisionService.class);
    private final ArchiveLifecycleService lifecycleService = mock(ArchiveLifecycleService.class);
    private final AccountingSystemPort accountingNo = mock(AccountingSystemPort.class, "accountingNo");
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class, "accounting");
    private final SysAdminService sysAdminService = mock(SysAdminService.class);
}
