package com.fssc.archive.todo.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.notify.ArchiveMessagePushService;
import com.fssc.archive.todo.entity.ArNotice;
import com.fssc.archive.todo.mapper.ArNoticeMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveNoticeService {

    private static final DateTimeFormatter DUE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ArNoticeMapper noticeMapper;
    private final ArchiveMessagePushService messagePushService;

    public Map<String, Object> list(int limit) {
        Long userId = currentUserId();
        int size = Math.max(1, Math.min(limit, 50));
        List<ArNotice> rows = ArchiveDatabaseDialect.selectTop(noticeMapper, new LambdaQueryWrapper<ArNotice>()
                .eq(ArNotice::getUserId, userId)
                .orderByDesc(ArNotice::getCreateTime)
                .orderByDesc(ArNotice::getId), size);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unreadCount", unreadCount(userId));
        result.put("items", rows.stream().map(this::view).toList());
        return result;
    }

    public long unreadCount() {
        return unreadCount(currentUserId());
    }

    public void markRead(Long noticeId) {
        if (noticeId == null || noticeId <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "站内信ID非法");
        }
        Long userId = currentUserId();
        ArNotice notice = noticeMapper.selectById(noticeId);
        if (notice == null || !userId.equals(notice.getUserId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "站内信不存在");
        }
        if (notice.getReadAt() == null) {
            noticeMapper.update(null, new LambdaUpdateWrapper<ArNotice>()
                    .set(ArNotice::getReadAt, LocalDateTime.now())
                    .eq(ArNotice::getId, noticeId)
                    .eq(ArNotice::getUserId, userId)
                    .isNull(ArNotice::getReadAt));
        }
    }

    public void markAllRead() {
        Long userId = currentUserId();
        noticeMapper.update(null, new LambdaUpdateWrapper<ArNotice>()
                .set(ArNotice::getReadAt, LocalDateTime.now())
                .eq(ArNotice::getUserId, userId)
                .isNull(ArNotice::getReadAt));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public boolean notifyBorrow(ArHandover handover, boolean overdue) {
        if (handover.getTenantId() == null || handover.getCustodianId() == null || handover.getId() == null) {
            return false;
        }
        String type = overdue ? "BORROW_OVERDUE" : "BORROW_DUE_SOON";
        String dedupKey = overdue
                ? type + ":" + handover.getId()
                : type + ":" + handover.getId() + ":" + LocalDate.now();
        Long count = noticeMapper.selectCount(new LambdaQueryWrapper<ArNotice>()
                .eq(ArNotice::getUserId, handover.getCustodianId())
                .eq(ArNotice::getDedupKey, dedupKey));
        if (count != null && count > 0) {
            return false;
        }

        String due = handover.getDueAt() == null ? "待同步" : handover.getDueAt().format(DUE_FORMAT);
        String handoverNo = handover.getHandoverNo() == null ? String.valueOf(handover.getId()) : handover.getHandoverNo();
        ArNotice notice = new ArNotice();
        notice.setTenantId(handover.getTenantId());
        notice.setUserId(handover.getCustodianId());
        notice.setNoticeType(type);
        notice.setBizId(handover.getId());
        notice.setArchiveId(handover.getArchiveId());
        notice.setTitle(overdue ? "实物借阅已逾期" : "实物借阅即将到期");
        notice.setContent("交接单 " + handoverNo + " 应还时间 " + due
                + (overdue ? "，请尽快办理归还。" : "，请按时办理归还。"));
        notice.setRoute("/lifecycle?panel=returnArchive&archiveId=" + handover.getArchiveId()
                + "&handoverId=" + handover.getId());
        notice.setDedupKey(dedupKey);
        try {
            noticeMapper.insert(notice);
            try {
                messagePushService.push(notice);
            } catch (Exception ex) {
                log.warn("[站内信] 外部推送失败（不影响站内信）：{}", ex.getMessage());
            }
            return true;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    private long unreadCount(Long userId) {
        Long count = noticeMapper.selectCount(new LambdaQueryWrapper<ArNotice>()
                .eq(ArNotice::getUserId, userId)
                .isNull(ArNotice::getReadAt));
        return count == null ? 0L : count;
    }

    private Map<String, Object> view(ArNotice notice) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", notice.getId());
        row.put("noticeType", notice.getNoticeType());
        row.put("title", notice.getTitle());
        row.put("content", notice.getContent());
        row.put("route", notice.getRoute());
        row.put("archiveId", notice.getArchiveId());
        row.put("bizId", notice.getBizId());
        row.put("readAt", notice.getReadAt());
        row.put("read", notice.getReadAt() != null);
        row.put("time", notice.getCreateTime());
        return row;
    }

    private Long currentUserId() {
        if (UserContext.get() == null || UserContext.get().getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        if (UserContext.get().isPlatform()) {
            throw new BizException(ErrorCode.TENANT_ONLY, "仅租户用户可查看站内信");
        }
        return UserContext.get().getUserId();
    }
}
