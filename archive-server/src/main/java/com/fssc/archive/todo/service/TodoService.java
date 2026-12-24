package com.fssc.archive.todo.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.ArchiveApproval;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.ArchiveApprovalMapper;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TodoService {

    private final ArSubmissionMapper submissionMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArchiveAccessLogMapper accessMapper;
    private final ArchiveDestroyApprovalMapper destroyMapper;
    private final ArchiveApprovalMapper approvalMapper;
    private final ArHandoverMapper handoverMapper;
    private final ArchiveNoticeService noticeService;

    @Value("${archive.borrow-remind.ahead-days:3}")
    private int remindAheadDays;

    public Map<String, Object> overview(int limit) {
        int size = Math.max(1, Math.min(limit, 20));
        List<Map<String, Object>> categories = new ArrayList<>();

        List<ArSubmission> returned = ArchiveDatabaseDialect.selectTop(submissionMapper,
                new LambdaQueryWrapper<ArSubmission>()
                        .eq(ArSubmission::getStatus, "RETURNED")
                        .orderByDesc(ArSubmission::getUpdateTime), size);
        categories.add(category("SUBMIT", "待提交", "已退回的提交单需补充后重新提交", "/lifecycle?status=RETURNED",
                countSubmissions("RETURNED"), returned.stream().map(row -> item(row.getId(),
                        first(row.getTitle(), row.getSubmissionNo()),
                        first(row.getSubmissionNo(), row.getBizNo()), row.getUpdateTime(), "/lifecycle?submissionId=" + row.getId())).toList()));

        List<ArSubmission> received = ArchiveDatabaseDialect.selectTop(submissionMapper,
                new LambdaQueryWrapper<ArSubmission>()
                        .eq(ArSubmission::getStatus, "RECEIVED")
                        .orderByAsc(ArSubmission::getCreateTime), size);
        categories.add(category("RECEIVE", "待接收", "外部推送或人工提交的单据等待接收", "/lifecycle?status=RECEIVED",
                countSubmissions("RECEIVED"), received.stream().map(row -> item(row.getId(),
                        first(row.getTitle(), row.getSubmissionNo()),
                        first(row.getSubmissionNo(), row.getBizNo()), row.getCreateTime(), "/lifecycle?submissionId=" + row.getId())).toList()));

        List<OpArchive> pending = ArchiveDatabaseDialect.selectTop(archiveMapper, new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveStatus, "PENDING")
                .orderByAsc(OpArchive::getCreateTime), size);
        categories.add(category("ARCHIVE", "待归档", "完成载体整理与四性校验后执行归档", "/archive/filing",
                countArchives("PENDING", null), pending.stream().map(row -> item(row.getId(),
                        first(row.getTitle(), row.getArchiveNo()), row.getArchiveNo(), row.getCreateTime(),
                        "/archive/filing?archiveId=" + row.getId())).toList()));

        List<Map<String, Object>> approvals = new ArrayList<>();
        long approvalCount = 0;
        List<ArchiveAccessLog> accessRows = ArchiveDatabaseDialect.selectTop(accessMapper,
                new LambdaQueryWrapper<ArchiveAccessLog>()
                        .eq(ArchiveAccessLog::getApprovalStatus, "PENDING")
                        .orderByAsc(ArchiveAccessLog::getCreateTime), size);
        approvalCount += countAccess();
        for (ArchiveAccessLog row : accessRows) {
            approvals.add(item(row.getId(), "调阅申请 " + first(row.getAccessNo(), "待同步"),
                    first(row.getAccessNo(), "档案 #" + row.getArchiveId()), row.getCreateTime(),
                    "/archive/access?accessId=" + row.getId()));
        }
        List<ArchiveDestroyApproval> destroyRows = ArchiveDatabaseDialect.selectTop(destroyMapper,
                new LambdaQueryWrapper<ArchiveDestroyApproval>()
                        .eq(ArchiveDestroyApproval::getApprovalStatus, "PENDING")
                        .orderByAsc(ArchiveDestroyApproval::getCreateTime), size);
        approvalCount += countDestroy();
        for (ArchiveDestroyApproval row : destroyRows) {
            if (approvals.size() >= size) break;
            approvals.add(item(row.getId(), "销毁申请 " + first(row.getDestroyCode(), "待同步"),
                    first(row.getDestroyCode(), row.getDestroyReason()), row.getCreateTime(),
                    "/archive/destroy?destroyId=" + row.getId()));
        }
        // 归档审批按审批单取，不再按 archive_status 推断：
        // ① 本机审批与外部 FSSC 回调共用一张单，待办能直接落到签署面板（panel=approval）；
        // ② 只有持归档审批权限的人看到「待审批」，立卷人不该看到一个自己点不了的待办。
        if (canApproveArchive()) {
            List<ArchiveApproval> approvalRows = ArchiveDatabaseDialect.selectTop(approvalMapper,
                    new LambdaQueryWrapper<ArchiveApproval>()
                            .eq(ArchiveApproval::getStatus, "PENDING")
                            .orderByAsc(ArchiveApproval::getCreateTime), size);
            approvalCount += countApprovals();
            List<Long> approvalArchiveIds = new ArrayList<>();
            for (ArchiveApproval row : approvalRows) {
                if (row.getArchiveId() != null) approvalArchiveIds.add(row.getArchiveId());
            }
            Map<Long, OpArchive> approvalArchives = new LinkedHashMap<>();
            if (!approvalArchiveIds.isEmpty()) {
                for (OpArchive a : archiveMapper.selectBatchIds(approvalArchiveIds)) {
                    approvalArchives.put(a.getId(), a);
                }
            }
            for (ArchiveApproval row : approvalRows) {
                if (approvals.size() >= size) break;
                OpArchive a = approvalArchives.get(row.getArchiveId());
                String no = a == null ? "档案 #" + row.getArchiveId() : first(a.getArchiveNo(), "#" + row.getArchiveId());
                approvals.add(item(row.getId(), "归档审批 " + no,
                        a == null ? "待审批归档" : first(a.getTitle(), a.getArchiveType()),
                        row.getCreateTime(),
                        "/archive/filing?archiveId=" + row.getArchiveId()
                                + "&panel=approval&approvalId=" + row.getId()));
            }
        }
        categories.add(category("APPROVAL", "待审批", "调阅、销毁与归档审批等待处理", "/archive/access",
                approvalCount, approvals));

        LocalDateTime now = LocalDateTime.now();
        List<ArHandover> borrows = ArchiveDatabaseDialect.selectTop(handoverMapper, new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getAction, "BORROW")
                .in(ArHandover::getStatus, List.of("PENDING", "APPROVED", "OVERDUE"))
                .orderByAsc(ArHandover::getDueAt), size);
        long borrowCount = handoverMapper.selectCount(new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getAction, "BORROW")
                .in(ArHandover::getStatus, List.of("PENDING", "APPROVED", "OVERDUE")));
        categories.add(category("RETURN", "待归还", "临期与逾期借阅集中提醒，请及时归还", "/archive/access",
                borrowCount, borrows.stream().map(row -> {
                    boolean overdue = "OVERDUE".equals(row.getStatus())
                            || (row.getDueAt() != null && row.getDueAt().isBefore(now));
                    boolean dueSoon = !overdue && row.getDueAt() != null
                            && !row.getDueAt().toLocalDate().isAfter(LocalDate.now().plusDays(Math.max(0, remindAheadDays)));
                    Map<String, Object> todo = item(row.getId(),
                            "借阅归还 " + first(row.getHandoverNo(), "待同步"),
                            first(row.getHandoverNo(), "档案 #" + row.getArchiveId(), "应还 " + dateTime(row.getDueAt())),
                            row.getDueAt(), "PENDING".equals(row.getStatus()) && row.getAccessLogId() != null
                                    ? "/archive/access?accessId=" + row.getAccessLogId()
                                    : "/lifecycle?panel=returnArchive&archiveId=" + row.getArchiveId() + "&handoverId=" + row.getId());
                    todo.put("overdue", overdue);
                    todo.put("dueSoon", dueSoon);
                    return todo;
                }).toList()));

        LocalDate today = LocalDate.now();
        List<OpArchive> expired = ArchiveDatabaseDialect.selectTop(archiveMapper, new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                .isNotNull(OpArchive::getDestroyDate)
                .le(OpArchive::getDestroyDate, today)
                .orderByAsc(OpArchive::getDestroyDate), size);
        long expiredCount = archiveMapper.selectCount(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                .isNotNull(OpArchive::getDestroyDate)
                .le(OpArchive::getDestroyDate, today));
        categories.add(category("APPRAISAL", "待鉴定", "保管期限已届满，需完成价值研判", "/archive/library?expiring=0",
                expiredCount, expired.stream().map(row -> item(row.getId(),
                        first(row.getTitle(), row.getArchiveNo()),
                        first(row.getArchiveNo(), "到期日 " + row.getDestroyDate()), row.getDestroyDate().atStartOfDay(),
                        "/archive/library?expiring=0&archiveId=" + row.getId())).toList()));

        long total = categories.stream().mapToLong(row -> ((Number) row.get("count")).longValue()).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("unreadNoticeCount", noticeService.unreadCount());
        result.put("categories", categories);
        return result;
    }

    private long countSubmissions(String status) {
        return submissionMapper.selectCount(new LambdaQueryWrapper<ArSubmission>().eq(ArSubmission::getStatus, status));
    }

    private long countArchives(String status, LocalDate before) {
        LambdaQueryWrapper<OpArchive> query = new LambdaQueryWrapper<OpArchive>().eq(OpArchive::getArchiveStatus, status);
        if (before != null) query.le(OpArchive::getDestroyDate, before);
        return archiveMapper.selectCount(query);
    }

    private long countAccess() {
        return accessMapper.selectCount(new LambdaQueryWrapper<ArchiveAccessLog>()
                .eq(ArchiveAccessLog::getApprovalStatus, "PENDING"));
    }

    private long countDestroy() {
        return destroyMapper.selectCount(new LambdaQueryWrapper<ArchiveDestroyApproval>()
                .eq(ArchiveDestroyApproval::getApprovalStatus, "PENDING"));
    }

    /** 待审批归档单数（本机审批与外部流程共用的那张单） */
    private long countApprovals() {
        return approvalMapper.selectCount(new LambdaQueryWrapper<ArchiveApproval>()
                .eq(ArchiveApproval::getStatus, "PENDING"));
    }

    /** 当前登录人是否持有归档审批权限（通配 *:*:* 视同持有） */
    private boolean canApproveArchive() {
        LoginUser user = UserContext.get();
        return user != null && user.hasPerm("compliance:archive:approve");
    }

    private Map<String, Object> category(String key, String label, String hint, String route,
                                         long count, List<Map<String, Object>> items) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", key);
        row.put("label", label);
        row.put("hint", hint);
        row.put("route", route);
        row.put("count", count);
        row.put("items", items);
        return row;
    }

    private Map<String, Object> item(Long id, String title, String subtitle, Object time, String route) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("title", title);
        row.put("subtitle", subtitle);
        row.put("time", time);
        row.put("route", route);
        return row;
    }

    private String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value.trim();
        }
        return "—";
    }

    private String dateTime(Object value) {
        if (value == null) return "—";
        if (value instanceof java.time.LocalDateTime time) return time.format(DateTimeFormatter.ofPattern("MM-dd HH:mm"));
        return String.valueOf(value);
    }
}
