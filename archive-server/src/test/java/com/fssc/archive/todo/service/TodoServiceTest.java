package com.fssc.archive.todo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.ArchiveApproval;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.ArchiveApprovalMapper;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;
import com.fssc.archive.common.enums.SubjectType;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;

class TodoServiceTest {

    private ArSubmissionMapper submissionMapper;
    private OpArchiveMapper archiveMapper;
    private ArchiveAccessLogMapper accessMapper;
    private ArchiveDestroyApprovalMapper destroyMapper;
    private ArchiveApprovalMapper approvalMapper;
    private ArHandoverMapper handoverMapper;
    private ArchiveNoticeService noticeService;
    private TodoService service;

    @BeforeEach
    void setUp() {
        submissionMapper = mock(ArSubmissionMapper.class);
        archiveMapper = mock(OpArchiveMapper.class);
        accessMapper = mock(ArchiveAccessLogMapper.class);
        destroyMapper = mock(ArchiveDestroyApprovalMapper.class);
        approvalMapper = mock(ArchiveApprovalMapper.class);
        handoverMapper = mock(ArHandoverMapper.class);
        noticeService = mock(ArchiveNoticeService.class);
        when(noticeService.unreadCount()).thenReturn(2L);
        service = new TodoService(submissionMapper, archiveMapper, accessMapper, destroyMapper, approvalMapper,
                handoverMapper, noticeService);
        ReflectionTestUtils.setField(service, "remindAheadDays", 3);
        LoginUser user = new LoginUser();
        user.setSubjectType(SubjectType.TENANT);
        user.setUserId(7L);
        // 归档审批待办只对持审批权限的人可见（立卷人不该看到一个自己点不了的待办）
        user.setPerms(Set.of("compliance:archive:approve"));
        UserContext.set(user);

        ArSubmission returned = new ArSubmission();
        returned.setId(11L);
        returned.setTitle("退回凭证单");
        returned.setSubmissionNo("SUB-11");
        returned.setStatus("RETURNED");
        returned.setUpdateTime(LocalDateTime.now());
        ArSubmission received = new ArSubmission();
        received.setId(12L);
        received.setTitle("待接收凭证单");
        received.setSubmissionNo("SUB-12");
        received.setStatus("RECEIVED");
        received.setCreateTime(LocalDateTime.now());
        when(submissionMapper.selectPage(any(Page.class), any()))
                .thenAnswer(records(List.of(returned)))
                .thenAnswer(records(List.of(received)));
        when(submissionMapper.selectCount(any())).thenReturn(2L, 3L);

        OpArchive pending = archive(21L, "PENDING", null);
        OpArchive expired = archive(23L, "ARCHIVED", LocalDate.now().minusDays(1));
        when(archiveMapper.selectPage(any(Page.class), any()))
                .thenAnswer(records(List.of(pending)))
                .thenAnswer(records(List.of(expired)));
        when(archiveMapper.selectCount(any())).thenReturn(4L, 1L);

        ArchiveAccessLog access = new ArchiveAccessLog();
        access.setId(31L);
        access.setAccessNo("JY-31");
        access.setArchiveId(21L);
        access.setApprovalStatus("PENDING");
        access.setCreateTime(LocalDateTime.now());
        when(accessMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(access)));
        when(accessMapper.selectCount(any())).thenReturn(6L);

        ArchiveDestroyApproval destroy = new ArchiveDestroyApproval();
        destroy.setId(32L);
        destroy.setDestroyCode("XH-32");
        destroy.setDestroyReason("到期销毁");
        destroy.setApprovalStatus("PENDING");
        destroy.setCreateTime(LocalDateTime.now());
        when(destroyMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(destroy)));
        when(destroyMapper.selectCount(any())).thenReturn(7L);

        // 归档审批：待办按审批单取（本机审批与外部回调共用一张单）
        ArchiveApproval approval = new ArchiveApproval();
        approval.setId(51L);
        approval.setArchiveId(22L);
        approval.setRoundNo(1);
        approval.setStatus("PENDING");
        approval.setCreateTime(LocalDateTime.now());
        when(approvalMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(approval)));
        when(approvalMapper.selectCount(any())).thenReturn(5L);

        ArHandover borrow = new ArHandover();
        borrow.setId(41L);
        borrow.setHandoverNo("JJ-41");
        borrow.setArchiveId(22L);
        borrow.setAction("BORROW");
        borrow.setStatus("APPROVED");
        borrow.setDueAt(LocalDateTime.now().plusDays(1));
        when(handoverMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(borrow)));
        when(handoverMapper.selectCount(any())).thenReturn(8L);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void aggregatesSixCategoriesAndEveryItemHasRoute() {
        Map<String, Object> result = service.overview(5);

        assertEquals(36L, result.get("total"));
        assertEquals(2L, result.get("unreadNoticeCount"));
        List<Map<String, Object>> categories = categories(result);
        assertEquals(List.of("SUBMIT", "RECEIVE", "ARCHIVE", "APPROVAL", "RETURN", "APPRAISAL"),
                categories.stream().map(row -> row.get("key")).toList());
        assertEquals(List.of(2L, 3L, 4L, 18L, 8L, 1L),
                categories.stream().map(row -> ((Number) row.get("count")).longValue()).toList());
        categories.forEach(category -> {
            assertFalse(((String) category.get("route")).isBlank());
            items(category).forEach(item -> assertFalse(((String) item.get("route")).isBlank()));
        });
    }

    @Test
    void approvalMergesAccessDestroyAndPendingArchiveApproval() {
        List<Map<String, Object>> approvals = items(categories(service.overview(5)).get(3));
        assertEquals(3, approvals.size());
        assertEquals("/archive/access?accessId=31", approvals.get(0).get("route"));
        assertEquals("/archive/destroy?destroyId=32", approvals.get(1).get("route"));
        // 归档审批直达签署面板（panel=approval），不再只落在归档整理页让人自己找卷
        assertEquals("/archive/filing?archiveId=22&panel=approval&approvalId=51", approvals.get(2).get("route"));
        assertEquals(1, items(categories(service.overview(1)).get(3)).size());
    }

    @Test
    void borrowItemCarriesDueSoonAndOverdueFlags() {
        Map<String, Object> borrow = items(categories(service.overview(5)).get(4)).get(0);
        assertEquals(true, borrow.get("dueSoon"));
        assertEquals(false, borrow.get("overdue"));

        ArHandover overdue = new ArHandover();
        overdue.setId(42L);
        overdue.setHandoverNo("JJ-42");
        overdue.setArchiveId(23L);
        overdue.setStatus("APPROVED");
        overdue.setDueAt(LocalDateTime.now().minusHours(1));
        when(handoverMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(overdue)));
        Map<String, Object> late = items(categories(service.overview(5)).get(4)).get(0);
        assertEquals(true, late.get("overdue"));
        assertEquals(false, late.get("dueSoon"));
    }

    @Test
    void expiredAppraisalCarriesLibraryDeepLink() {
        Map<String, Object> appraisal = categories(service.overview(5)).get(5);
        Map<String, Object> item = items(appraisal).get(0);
        assertEquals(23L, item.get("id"));
        assertTrue(((String) item.get("route")).contains("/archive/library?expiring=0&archiveId=23"));
    }

    @Test
    void submissionTitleDoesNotDuplicateSubmissionNumber() {
        Map<String, Object> submit = categories(service.overview(5)).get(0);
        assertEquals("退回凭证单", items(submit).get(0).get("title"));
        assertEquals("SUB-11", items(submit).get(0).get("subtitle"));
    }

    private static OpArchive archive(Long id, String status, LocalDate destroyDate) {
        OpArchive row = new OpArchive();
        row.setId(id);
        row.setArchiveNo("AR-" + id);
        row.setTitle("案卷 " + id);
        row.setArchiveStatus(status);
        row.setDestroyDate(destroyDate);
        row.setCreateTime(LocalDateTime.now());
        row.setUpdateTime(LocalDateTime.now());
        return row;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> categories(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("categories");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> category) {
        return (List<Map<String, Object>>) category.get("items");
    }

    private static <T> Answer<Page<T>> records(List<T> rows) {
        return invocation -> {
            Page<T> page = invocation.getArgument(0);
            page.setRecords(rows);
            return page;
        };
    }
}
