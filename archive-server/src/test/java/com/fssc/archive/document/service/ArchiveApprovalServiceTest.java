package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.enums.SubjectType;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveApproval;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveApprovalMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.facade.ArchiveFacade;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.sys.SysAdminService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;

/**
 * 归档本机审批的红线用例：职责分离、完整性前置、驳回意见必填、回调幂等。
 *
 * <p>这些分支决定「卷会不会被错误定稿」，都以服务层行为断言，不依赖流程引擎在场。</p>
 */
class ArchiveApprovalServiceTest {

    private ArchiveApprovalMapper approvalMapper;
    private OpArchiveMapper archiveMapper;
    private ArchiveFacade facade;
    private ArchiveApprovalMode mode;
    private SysAdminService sysAdminService;
    private AccountingSystemPort accounting;
    private ArchiveApprovalService service;

    @BeforeEach
    void setUp() {
        approvalMapper = mock(ArchiveApprovalMapper.class);
        archiveMapper = mock(OpArchiveMapper.class);
        facade = mock(ArchiveFacade.class);
        mode = mock(ArchiveApprovalMode.class);
        sysAdminService = mock(SysAdminService.class);
        accounting = mock(AccountingSystemPort.class);
        when(mode.localEnabled()).thenReturn(true);
        when(sysAdminService.displayNames(any())).thenReturn(Map.of());
        service = new ArchiveApprovalService(approvalMapper, archiveMapper, facade, mode,
                sysAdminService, accounting, new ObjectMapper());
        LoginUser user = new LoginUser();
        user.setSubjectType(SubjectType.TENANT);
        user.setUserId(9L);
        user.setRealName("冯远");
        UserContext.set(user);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        TenantContext.clear();
    }

    @Test
    void decideRejectsSelfApprovalByFilingUser() {
        // 立卷人本人打开审批入口时，服务端必须挡住（职责分离）
        LoginUser self = new LoginUser();
        self.setSubjectType(SubjectType.TENANT);
        self.setUserId(24L);
        self.setRealName("陈岚");
        UserContext.set(self);

        ArchiveApproval round = round(1L, 100L, "PENDING", 24L);
        when(approvalMapper.selectById(1L)).thenReturn(round);
        OpArchive archive = archive(100L, "ARCHIVING");
        archive.setFilingUserId(24L);
        when(archiveMapper.selectById(100L)).thenReturn(archive);

        TenantContext.callAs(1L, () -> {
            BizException ex = assertThrows(BizException.class,
                    () -> service.decide(1L, true, null));
            assertTrue(ex.getMessage().contains("本人"), ex.getMessage());
        });
        verify(facade, never()).handleArchiveApproval(anyLong(), anyBoolean());
    }

    @Test
    void decideApprovalStopsOnPreArchiveFailures() {
        ArchiveApproval round = round(2L, 101L, "PENDING", 24L);
        when(approvalMapper.selectById(2L)).thenReturn(round);
        OpArchive archive = archive(101L, "ARCHIVING");
        archive.setFilingUserId(24L);
        when(archiveMapper.selectById(101L)).thenReturn(archive);
        when(facade.preArchiveFailures(101L))
                .thenReturn(List.of("完整性哈希与归档快照不一致（归档文件或关键元数据已被改动）"));

        TenantContext.callAs(1L, () -> {
            BizException ex = assertThrows(BizException.class,
                    () -> service.decide(2L, true, null));
            assertTrue(ex.getMessage().contains("不能通过审批"), ex.getMessage());
        });
        verify(facade, never()).handleArchiveApproval(anyLong(), anyBoolean());
    }

    @Test
    void decideRejectRequiresReasonAtLeastFiveChars() {
        ArchiveApproval round = round(3L, 102L, "PENDING", 24L);
        when(approvalMapper.selectById(3L)).thenReturn(round);
        when(archiveMapper.selectById(102L)).thenReturn(archive(102L, "ARCHIVING"));

        TenantContext.callAs(1L, () -> {
            BizException ex = assertThrows(BizException.class,
                    () -> service.decide(3L, false, "不行"));
            assertTrue(ex.getMessage().contains("至少 5 个字"), ex.getMessage());
        });
        verify(facade, never()).handleArchiveApproval(anyLong(), anyBoolean());
    }

    @Test
    void decideRejectMarksRoundAndLeavesArchivePending() {
        ArchiveApproval round = round(4L, 103L, "PENDING", 24L);
        when(approvalMapper.selectById(4L)).thenReturn(round);
        when(archiveMapper.selectById(103L)).thenReturn(archive(103L, "ARCHIVING"));
        when(archiveMapper.selectOne(any())).thenReturn(archive(103L, "PENDING"));

        TenantContext.callAs(1L, () -> {
            ArchiveApproval decided = service.decide(4L, false, "  卷内第 3 件缺签收记录，请补签后重提  ");
            assertEquals("REJECTED", decided.getStatus());
            assertEquals("卷内第 3 件缺签收记录，请补签后重提", decided.getRemark());
            assertNotNull(decided.getDecidedAt());
            assertEquals(9L, decided.getApproverId());
        });
        verify(facade).handleArchiveApproval(103L, false);
        verify(approvalMapper).updateById(round);
    }

    @Test
    void externalCallbackIgnoresDuplicateAfterLocalDecision() {
        // 本机已签署：外部回调只能被忽略，不得把已驳回的卷再批一次
        ArchiveApproval decided = round(5L, 104L, "APPROVED", 24L);
        decided.setSource("LOCAL");
        when(approvalMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(decided)));

        service.handleExternalCallback(104L, false, 32L);

        verify(facade, never()).handleArchiveApproval(anyLong(), anyBoolean());
        verify(approvalMapper, never()).updateById(any(ArchiveApproval.class));
    }

    @Test
    void externalCallbackMarksRoundFromFsscWhenItSettles() {
        ArchiveApproval round = round(6L, 105L, "PENDING", 24L);
        when(approvalMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(round)));
        when(archiveMapper.selectById(105L)).thenReturn(archive(105L, "ARCHIVED"));

        TenantContext.callAs(1L, () -> service.handleExternalCallback(105L, true, 32L));

        ArgumentCaptor<ArchiveApproval> captor = ArgumentCaptor.forClass(ArchiveApproval.class);
        verify(approvalMapper).updateById(captor.capture());
        ArchiveApproval saved = captor.getValue();
        assertEquals("APPROVED", saved.getStatus());
        assertEquals("FSSC", saved.getSource());
        assertEquals(32L, saved.getApproverId());
        assertNotNull(saved.getDecidedAt());
        verify(facade).handleArchiveApproval(105L, true);
    }

    private static ArchiveApproval round(Long id, Long archiveId, String status, Long applicantId) {
        ArchiveApproval round = new ArchiveApproval();
        round.setId(id);
        round.setArchiveId(archiveId);
        round.setRoundNo(1);
        round.setStatus(status);
        round.setApplicantId(applicantId);
        round.setSource("LOCAL");
        round.setCreateTime(LocalDateTime.now());
        return round;
    }

    private static OpArchive archive(Long id, String status) {
        OpArchive archive = new OpArchive();
        archive.setId(id);
        archive.setArchiveNo("AR-" + id);
        archive.setTitle("案卷 " + id);
        archive.setArchiveStatus(status);
        archive.setLifecycleStage(status);
        return archive;
    }

    private static <T> Answer<Page<T>> records(List<T> rows) {
        return invocation -> {
            Page<T> page = invocation.getArgument(0);
            page.setRecords(rows);
            return page;
        };
    }
}
