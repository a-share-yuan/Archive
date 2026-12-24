package com.fssc.archive.notify;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.todo.entity.ArNotice;

class ArchiveMessagePushServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private ArNotice notice() {
        ArNotice notice = new ArNotice();
        notice.setNoticeType("BORROW_OVERDUE");
        notice.setTitle("实物借阅已逾期");
        notice.setContent("交接单 HO001 已逾期，请尽快归还");
        notice.setArchiveId(10L);
        notice.setBizId(20L);
        notice.setRoute("/lifecycle?panel=returnArchive&archiveId=10");
        return notice;
    }

    @Test
    void wecomPayloadUsesTextMessage() throws Exception {
        String json = ArchiveMessagePushService.payload("wecom", notice(), mapper);
        String lower = json.toLowerCase();
        assertTrue(lower.contains("\"msgtype\":\"text\""));
        assertTrue(json.contains("会计档案"));
        assertTrue(json.contains("实物借阅已逾期"));
    }

    @Test
    void genericPayloadIncludesRoutingFields() throws Exception {
        String json = ArchiveMessagePushService.payload("generic", notice(), mapper);
        assertTrue(json.contains("\"noticeType\":\"BORROW_OVERDUE\""));
        assertTrue(json.contains("\"archiveId\":10"));
        assertTrue(json.contains("\"bizId\":20"));
        assertTrue(json.contains("\"route\":\"/lifecycle?panel=returnArchive&archiveId=10\""));
    }

    @Test
    void disabledPushReturnsFalseWithoutNetwork() {
        ArchiveMessagePushService service = new ArchiveMessagePushService(mapper, false, "http://127.0.0.1:1/hook", "generic", 1);
        assertFalse(service.push(notice()));
    }
}
