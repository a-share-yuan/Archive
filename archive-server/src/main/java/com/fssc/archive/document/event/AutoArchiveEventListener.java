package com.fssc.archive.document.event;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.fssc.archive.document.service.AutoArchiveService;
import com.fssc.archive.framework.tenant.TenantContext;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class AutoArchiveEventListener {

    private final AutoArchiveService autoArchiveService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBusinessCompleted(AutoArchiveEvent event) {
        try {
            TenantContext.callAs(event.tenantId(),
                    () -> autoArchiveService.process(event.sourceType(), event.sourceId()));
        } catch (Exception error) {
            log.error("[自动归档] 来源={} id={} 处理失败", event.sourceType(), event.sourceId(), error);
        }
    }
}
