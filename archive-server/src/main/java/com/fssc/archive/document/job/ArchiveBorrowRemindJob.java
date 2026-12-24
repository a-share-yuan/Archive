package com.fssc.archive.document.job;

import java.util.List;

import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.framework.job.ArchiveJobHeartbeat;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.service.ArchiveHandoverService;
import com.fssc.archive.todo.service.ArchiveNoticeService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveBorrowRemindJob {

    private final ArchiveHandoverService handoverService;
    private final ArchiveNoticeService noticeService;
    private final ArchiveJobHeartbeat jobHeartbeatService;

    @Value("${archive.borrow-remind.enabled:true}")
    private boolean enabled;

    @Value("${archive.borrow-remind.ahead-days:3}")
    private int aheadDays;

    @Scheduled(cron = "${archive.borrow-remind.cron:0 0 9 * * ?}")
    public void scanAndRemind() {
        if (!enabled) return;
        jobHeartbeatService.run("ArchiveBorrowRemindJob", () -> {
            try {
                int days = Math.max(0, Math.min(aheadDays, 90));
                List<ArHandover>[] holder = new List[1];
                TenantContext.runIgnoreTenant(() -> {
                    handoverService.markOverdue();
                    holder[0] = handoverService.borrowRemindList(days);
                });
                List<ArHandover> borrows = holder[0] == null ? List.of() : holder[0];
                int sent = 0;
                for (ArHandover borrow : borrows) {
                    if (borrow.getTenantId() == null || borrow.getCustodianId() == null) continue;
                    try {
                        TenantContext.callAs(borrow.getTenantId(), () -> {
                            if (noticeService.notifyBorrow(borrow, "OVERDUE".equals(borrow.getStatus()))) {
                                log.info("[借阅提醒] 交接单={} 领用人={} 状态={}",
                                        borrow.getHandoverNo(), borrow.getCustodianId(), borrow.getStatus());
                            }
                        });
                        sent++;
                    } catch (Exception ex) {
                        log.error("[借阅提醒] 交接单 {} 发信失败", borrow.getId(), ex);
                    }
                }
                log.info("[借阅提醒] 扫描 {} 条借阅，处理 {} 条，提前 {} 天", borrows.size(), sent, days);
            } catch (Exception ex) {
                log.error("[借阅提醒] 扫描异常", ex);
            }
        });
    }
}
