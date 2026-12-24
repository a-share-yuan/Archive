package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.sys.SysAdminService;

/** 调阅审批闸门（D-4/D-5/D-9）：身份绑定、仅待审批可签、授予独立生效。 */
class ArchiveAccessServiceTest {

    @BeforeEach
    void setContext() {
        LoginUser user = new LoginUser();
        user.setUserId(7L);
        user.setPerms(Set.of("compliance:archiveaccess:list", "compliance:archiveaccess:approve"));
        UserContext.set(user);
    }

    @AfterEach
    void clearContext() {
        UserContext.clear();
    }

    @Test
    void approveRejectsRequestThatIsNotPending() {
        ArchiveAccessLog log = accessLog("APPROVED", 8L);
        when(accessLogMapper.selectById(30L)).thenReturn(log);

        BizException ex = assertThrows(BizException.class,
                () -> service().approveAccess(30L, 9L, true, null));

        assertTrue(ex.getMessage().contains("仅待审批"));
        verify(accessLogMapper, never()).updateById(any(ArchiveAccessLog.class));
    }

    @Test
    void approveRejectsSelfApproval() {
        ArchiveAccessLog log = accessLog("PENDING", 7L);
        when(accessLogMapper.selectById(30L)).thenReturn(log);

        BizException ex = assertThrows(BizException.class,
                () -> service().approveAccess(30L, 7L, true, null));

        assertTrue(ex.getMessage().contains("申请人本人"));
        verify(accessLogMapper, never()).updateById(any(ArchiveAccessLog.class));
    }

    @Test
    void grantWritesGrantedGate() {
        ArchiveAccessLog log = accessLog("APPROVED", 8L);
        when(accessLogMapper.selectById(30L)).thenReturn(log);

        service().grantAccess(30L);

        ArgumentCaptor<ArchiveAccessLog> captor = ArgumentCaptor.forClass(ArchiveAccessLog.class);
        verify(accessLogMapper).updateById(captor.capture());
        assertNotNull(captor.getValue().getGrantedAt());
        assertEquals(7L, captor.getValue().getGrantedBy());
    }

    @Test
    void grantRejectsUnapprovedRequest() {
        ArchiveAccessLog log = accessLog("PENDING", 8L);
        when(accessLogMapper.selectById(30L)).thenReturn(log);

        assertThrows(BizException.class, () -> service().grantAccess(30L));

        verify(accessLogMapper, never()).updateById(any(ArchiveAccessLog.class));
    }

    private static ArchiveAccessLog accessLog(String status, Long requesterId) {
        ArchiveAccessLog log = new ArchiveAccessLog();
        log.setId(30L);
        log.setArchiveId(1L);
        log.setRequesterId(requesterId);
        log.setApprovalStatus(status);
        log.setAccessMedium("ELECTRONIC");
        return log;
    }

    private ArchiveAccessService service() {
        return new ArchiveAccessService(accessLogMapper, archiveMapper, accounting, sysAdminService, accountingNo);
    }

    private final ArchiveAccessLogMapper accessLogMapper = mock(ArchiveAccessLogMapper.class);
    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final AccountingSystemPort accounting = mock(AccountingSystemPort.class);
    private final AccountingSystemPort accountingNo = mock(AccountingSystemPort.class, "accountingNo");
    private final SysAdminService sysAdminService = mock(SysAdminService.class);
}
