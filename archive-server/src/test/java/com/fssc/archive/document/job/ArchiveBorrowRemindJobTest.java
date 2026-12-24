package com.fssc.archive.document.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fssc.archive.framework.job.ArchiveJobHeartbeat;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.service.ArchiveHandoverService;
import com.fssc.archive.todo.service.ArchiveNoticeService;

class ArchiveBorrowRemindJobTest {

    private ArchiveHandoverService handoverService;
    private ArchiveNoticeService noticeService;
    private ArchiveJobHeartbeat heartbeat;
    private ArchiveBorrowRemindJob job;

    @BeforeEach
    void setUp() {
        handoverService = mock(ArchiveHandoverService.class);
        noticeService = mock(ArchiveNoticeService.class);
        heartbeat = mock(ArchiveJobHeartbeat.class);
        job = new ArchiveBorrowRemindJob(handoverService, noticeService, heartbeat);
        ReflectionTestUtils.setField(job, "enabled", true);
        ReflectionTestUtils.setField(job, "aheadDays", 3);
        doAnswer(invocation -> {
            Runnable body = invocation.getArgument(1);
            body.run();
            return null;
        }).when(heartbeat).run(anyString(), any());
    }

    @Test
    void marksOverdueAndSendsDistinctDueSoonAndOverdueNotices() {
        ArHandover dueSoon = borrow(61L, "APPROVED", 1L);
        ArHandover overdue = borrow(62L, "OVERDUE", 2L);
        when(handoverService.borrowRemindList(3)).thenReturn(List.of(dueSoon, overdue));

        job.scanAndRemind();

        verify(handoverService).markOverdue();
        verify(handoverService).borrowRemindList(3);
        verify(noticeService).notifyBorrow(dueSoon, false);
        verify(noticeService).notifyBorrow(overdue, true);
    }

    @Test
    void oneRecipientFailureDoesNotStopRemainingNotices() {
        ArHandover first = borrow(61L, "APPROVED", 1L);
        ArHandover second = borrow(62L, "OVERDUE", 2L);
        when(handoverService.borrowRemindList(3)).thenReturn(List.of(first, second));
        when(noticeService.notifyBorrow(first, false)).thenThrow(new IllegalStateException("probe"));

        job.scanAndRemind();

        verify(noticeService).notifyBorrow(second, true);
    }

    @Test
    void disabledJobDoesNotScan() {
        ReflectionTestUtils.setField(job, "enabled", false);

        job.scanAndRemind();

        verify(handoverService, org.mockito.Mockito.never()).markOverdue();
        verify(heartbeat, org.mockito.Mockito.never()).run(anyString(), any());
    }

    private ArHandover borrow(Long id, String status, Long tenantId) {
        ArHandover handover = new ArHandover();
        handover.setId(id);
        handover.setTenantId(tenantId);
        handover.setCustodianId(7L);
        handover.setArchiveId(8L);
        handover.setHandoverNo("HO" + id);
        handover.setStatus(status);
        handover.setDueAt(LocalDateTime.now().plusDays(1));
        return handover;
    }
}
