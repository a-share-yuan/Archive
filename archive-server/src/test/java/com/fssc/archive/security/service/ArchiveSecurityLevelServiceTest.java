package com.fssc.archive.security.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.auth.mapper.SysUserMapper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.security.mapper.ArSecurityLevelChangeMapper;
import com.fssc.archive.sys.SysAdminService;

/** D-11 回归：系统任务身份下密级闸门不得把内部级档案判为不可读。 */
class ArchiveSecurityLevelServiceTest {

    @AfterEach
    void cleanup() {
        UserContext.clear();
    }

    @Test
    void anonymousThreadCannotReadInternalArchive() {
        assertEquals(1, service().clearance());
        assertThrows(BizException.class, () -> service().assertReadable(archive("INTERNAL")));
    }

    @Test
    void systemModeThreadCanReadInternalAndSecretArchive() {
        UserContext.runAsSystem(() -> {
            assertEquals(4, service().clearance());
            assertDoesNotThrow(() -> service().assertReadable(archive("INTERNAL")));
            assertDoesNotThrow(() -> service().assertReadable(archive("SECRET")));
        });
        // 退出系统任务后立即恢复匿名上限，避免标记泄漏到后续请求
        assertEquals(1, service().clearance());
    }

    private static OpArchive archive(String level) {
        OpArchive a = new OpArchive();
        a.setId(1L);
        a.setSecurityLevel(level);
        return a;
    }

    private ArchiveSecurityLevelService service() {
        return new ArchiveSecurityLevelService(archiveMapper, userMapper, changeMapper, sysAdminService);
    }

    private final OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final ArSecurityLevelChangeMapper changeMapper = mock(ArSecurityLevelChangeMapper.class);
    private final SysAdminService sysAdminService = mock(SysAdminService.class);
}
