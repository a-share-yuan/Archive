package com.fssc.archive.framework.log;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class OperLogAspect {
    private final ArchiveAuditService auditService;
    private final PlatformTransactionManager transactionManager;

    public OperLogAspect(ArchiveAuditService auditService, PlatformTransactionManager transactionManager) {
        this.auditService = auditService;
        this.transactionManager = transactionManager;
    }

    @Around("@annotation(operLog)")
    public Object around(ProceedingJoinPoint point, OperLog operLog) throws Throwable {
        var user = UserContext.get();
        if (user == null || user.getTenantId() == null || !TenantContext.hasContext()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "操作审计缺少登录或租户上下文");
        }
        HttpServletRequest request = currentRequest();
        String target = request == null
                ? point.getSignature().getDeclaringType().getSimpleName() + "#" + point.getSignature().getName()
                : request.getMethod() + " " + request.getRequestURI();
        String ip = clientIp(request);
        TransactionStatus transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
        try {
            Object result = point.proceed();
            auditService.record(user.getUsername(), operLog.module(), operLog.operType(),
                    target, operLog.desc(), ip, true, null);
            transactionManager.commit(transaction);
            return result;
        } catch (Throwable failure) {
            try {
                transactionManager.rollback(transaction);
            } catch (RuntimeException rollbackFailure) {
                log.error("[操作审计] 业务事务回滚失败 target={}", target, rollbackFailure);
            }
            try {
                auditService.recordFailure(user.getUsername(), operLog.module(), operLog.operType(),
                        target, operLog.desc(), ip, failure.getClass().getSimpleName() + ": " + failure.getMessage());
            } catch (RuntimeException auditFailure) {
                log.error("[操作审计] 失败留痕写入失败 target={}", target, auditFailure);
            }
            throw failure;
        }
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private static String clientIp(HttpServletRequest request) {
        return request == null ? null : request.getRemoteAddr();
    }
}
