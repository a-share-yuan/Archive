package com.fssc.archive.framework.log;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;

class OperLogAspectTest {
    private final ArchiveAuditService auditService = mock(ArchiveAuditService.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final TransactionStatus transaction = mock(TransactionStatus.class);
    private final ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
    private final OperLog annotation = mock(OperLog.class);
    private final OperLogAspect aspect = new OperLogAspect(auditService, transactionManager);

    @BeforeEach
    void setUp() throws Throwable {
        LoginUser user = new LoginUser();
        user.setUsername("auditor");
        user.setTenantId(7L);
        UserContext.set(user);
        TenantContext.set(7L);
        when(transactionManager.getTransaction(any())).thenReturn(transaction);
        when(annotation.module()).thenReturn("SYS");
        when(annotation.operType()).thenReturn("UPDATE");
        when(annotation.desc()).thenReturn("测试操作");
        var signature = mock(org.aspectj.lang.Signature.class);
        when(signature.getDeclaringType()).thenReturn(OperLogAspectTest.class);
        when(signature.getName()).thenReturn("operation");
        when(point.getSignature()).thenReturn(signature);
    }

    @AfterEach
    void clearContext() {
        UserContext.clear();
        TenantContext.clear();
    }

    @Test
    void commitsBusinessAndAuditTogether() throws Throwable {
        Object result = new Object();
        when(point.proceed()).thenReturn(result);

        assertSame(result, aspect.around(point, annotation));

        verify(auditService).record(anyString(), anyString(), anyString(), anyString(), anyString(), isNull(), anyBoolean(), isNull());
        verify(transactionManager).commit(transaction);
        verify(transactionManager, never()).rollback(any());
    }

    @Test
    void rollsBackAndRecordsBusinessFailureSeparately() throws Throwable {
        BizException failure = new BizException(400, "业务失败");
        when(point.proceed()).thenThrow(failure);

        assertSame(failure, assertThrows(BizException.class, () -> aspect.around(point, annotation)));

        verify(transactionManager).rollback(transaction);
        verify(auditService).recordFailure(anyString(), anyString(), anyString(), anyString(), anyString(), isNull(), anyString());
        verify(auditService, never()).record(anyString(), anyString(), anyString(), anyString(), anyString(), any(), anyBoolean(), any());
    }

    @Test
    void rollsBackWhenAuditAppendFails() throws Throwable {
        when(point.proceed()).thenReturn("result");
        when(auditService.record(anyString(), anyString(), anyString(), anyString(), anyString(), isNull(), anyBoolean(), isNull()))
                .thenThrow(new IllegalStateException("audit unavailable"));

        assertThrows(IllegalStateException.class, () -> aspect.around(point, annotation));

        verify(transactionManager).rollback(transaction);
        verify(transactionManager, never()).commit(any());
        verify(auditService).recordFailure(anyString(), anyString(), anyString(), anyString(), anyString(), isNull(), anyString());
    }

    @Test
    void rejectsAnnotatedOperationWithoutIdentity() throws Throwable {
        UserContext.clear();
        TenantContext.clear();

        assertThrows(BizException.class, () -> aspect.around(point, annotation));

        verify(point, never()).proceed();
        verify(transactionManager, never()).getTransaction(any());
    }
}
