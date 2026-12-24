package com.fssc.archive.todo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.dao.DuplicateKeyException;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.enums.SubjectType;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.notify.ArchiveMessagePushService;
import com.fssc.archive.todo.entity.ArNotice;
import com.fssc.archive.todo.mapper.ArNoticeMapper;

class ArchiveNoticeServiceTest {

    private ArNoticeMapper mapper;
    private ArchiveNoticeService service;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ArNoticeMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, ArNotice.class);
        mapper = mock(ArNoticeMapper.class);
        service = new ArchiveNoticeService(mapper, mock(ArchiveMessagePushService.class));
        LoginUser user = new LoginUser();
        user.setSubjectType(SubjectType.TENANT);
        user.setUserId(7L);
        UserContext.set(user);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void listReturnsUnreadCountAndReadState() {
        ArNotice notice = new ArNotice();
        notice.setId(1L);
        notice.setNoticeType("BORROW_DUE_SOON");
        notice.setTitle("实物借阅即将到期");
        notice.setContent("请按时归还");
        notice.setRoute("/lifecycle?panel=returnArchive");
        notice.setCreateTime(LocalDateTime.now());
        when(mapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(notice)));
        when(mapper.selectCount(any())).thenReturn(3L);

        Map<String, Object> result = service.list(10);
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");

        assertEquals(3L, result.get("unreadCount"));
        assertEquals(false, items.get(0).get("read"));
        assertEquals("/lifecycle?panel=returnArchive", items.get(0).get("route"));
    }

    @Test
    void cannotReadAnotherUsersNotice() {
        ArNotice notice = new ArNotice();
        notice.setId(1L);
        notice.setUserId(8L);
        when(mapper.selectById(1L)).thenReturn(notice);

        assertThrows(BizException.class, () -> service.markRead(1L));
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void marksOwnUnreadNotice() {
        ArNotice notice = new ArNotice();
        notice.setId(1L);
        notice.setUserId(7L);
        when(mapper.selectById(1L)).thenReturn(notice);

        service.markRead(1L);

        verify(mapper).update(any(), any());
    }

    @Test
    void dueSoonNoticeIsDeduplicatedByHandoverAndDate() {
        ArHandover handover = handover();
        when(mapper.selectCount(any())).thenReturn(0L, 1L);

        assertTrue(service.notifyBorrow(handover, false));
        assertFalse(service.notifyBorrow(handover, false));

        ArgumentCaptor<ArNotice> captor = ArgumentCaptor.forClass(ArNotice.class);
        verify(mapper, times(1)).insert(captor.capture());
        ArNotice saved = captor.getValue();
        assertEquals("BORROW_DUE_SOON", saved.getNoticeType());
        assertEquals(7L, saved.getUserId());
        assertTrue(saved.getDedupKey().endsWith(":" + java.time.LocalDate.now()));
        assertNull(saved.getReadAt());
    }

    @Test
    void overdueNoticeUsesIndependentDedupKey() {
        when(mapper.selectCount(any())).thenReturn(0L);
        service.notifyBorrow(handover(), false);
        service.notifyBorrow(handover(), true);

        ArgumentCaptor<ArNotice> captor = ArgumentCaptor.forClass(ArNotice.class);
        verify(mapper, times(2)).insert(captor.capture());
        assertEquals("BORROW_DUE_SOON:51:" + java.time.LocalDate.now(), captor.getAllValues().get(0).getDedupKey());
        assertEquals("BORROW_OVERDUE:51", captor.getAllValues().get(1).getDedupKey());
    }

    @Test
    void concurrentDuplicateInsertIsTreatedAsAlreadySent() {
        when(mapper.selectCount(any())).thenReturn(0L);
        when(mapper.insert(any(ArNotice.class))).thenThrow(new DuplicateKeyException("duplicate"));

        assertFalse(service.notifyBorrow(handover(), false));
    }

    @Test
    void skipsNoticeWithoutRecipient() {
        ArHandover handover = handover();
        handover.setCustodianId(null);

        assertFalse(service.notifyBorrow(handover, false));
        verify(mapper, never()).selectCount(any());
    }

    private ArHandover handover() {
        ArHandover handover = new ArHandover();
        handover.setId(51L);
        handover.setTenantId(1L);
        handover.setCustodianId(7L);
        handover.setArchiveId(8L);
        handover.setHandoverNo("HO202600051");
        handover.setDueAt(LocalDateTime.now().plusDays(1));
        return handover;
    }

    private static <T> Answer<Page<T>> records(List<T> rows) {
        return invocation -> {
            Page<T> page = invocation.getArgument(0);
            page.setRecords(rows);
            return page;
        };
    }
}
