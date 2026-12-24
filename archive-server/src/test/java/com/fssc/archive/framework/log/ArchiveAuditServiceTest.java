package com.fssc.archive.framework.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.tenant.TenantContext;

class ArchiveAuditServiceTest {
    private static final String SECRET = "audit-test-secret-0123456789abcdef";

    private final ArAuditLogChainMapper mapper = mock(ArAuditLogChainMapper.class);
    private final ArchiveDatabaseDialect database = new ArchiveDatabaseDialect("mysql");
    private final List<ArAuditLogChain> rows = new ArrayList<>();
    private ArchiveAuditService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(7L);
        var genesisInsert = doAnswer(invocation -> {
            Long tenantId = invocation.getArgument(0);
            if (rows.stream().noneMatch(row -> tenantId.equals(row.getTenantId()) && row.getChainSeq() == 0)) {
                ArAuditLogChain genesis = new ArAuditLogChain();
                genesis.setId(1L);
                genesis.setTenantId(tenantId);
                genesis.setChainSeq(0L);
                genesis.setEventType("GENESIS");
                genesis.setHashAlgorithm(invocation.getArgument(1));
                genesis.setUsername("SYSTEM");
                genesis.setModule("SYSTEM");
                genesis.setOperType("GENESIS");
                genesis.setSuccess(true);
                genesis.setPrevHash(invocation.getArgument(2));
                genesis.setRowHash(invocation.getArgument(3));
                genesis.setSignature(invocation.getArgument(4));
                genesis.setCreateTime(invocation.getArgument(5));
                rows.add(genesis);
            }
            return 1;
        });
        genesisInsert.when(mapper).insertGenesisMysql(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
        genesisInsert.when(mapper).insertGenesisDm(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
        genesisInsert.when(mapper).insertGenesisKingbase(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
        when(mapper.selectGenesisForUpdate(anyLong())).thenAnswer(invocation -> rows.stream()
                .filter(row -> row.getChainSeq() == 0)
                .filter(row -> invocation.getArgument(0).equals(row.getTenantId()))
                .findFirst().orElse(null));
        when(mapper.selectLastForUpdate(anyLong())).thenAnswer(invocation -> rows.stream()
                .filter(row -> invocation.getArgument(0).equals(row.getTenantId()))
                .max(Comparator.comparing(ArAuditLogChain::getChainSeq)).orElse(null));
        when(mapper.selectLastForUpdateMysql(anyLong())).thenAnswer(invocation -> rows.stream()
                .filter(row -> invocation.getArgument(0).equals(row.getTenantId()))
                .max(Comparator.comparing(ArAuditLogChain::getChainSeq)).orElse(null));
        doAnswer(invocation -> {
            ArAuditLogChain row = invocation.getArgument(0);
            row.setId((long) rows.size() + 1);
            rows.add(row);
            return 1;
        }).when(mapper).insertRow(any(ArAuditLogChain.class));
        when(mapper.selectChain(anyLong())).thenAnswer(invocation -> rows.stream()
                .filter(row -> invocation.getArgument(0).equals(row.getTenantId()))
                .sorted(Comparator.comparing(ArAuditLogChain::getChainSeq)).toList());
        service = new ArchiveAuditService(mapper, database, SECRET, new ArchiveCryptoService("legacy"));
    }

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    void appendsLinkedRowsAndVerifies() {
        ArAuditLogChain first = record("first");
        ArAuditLogChain second = record("second");

        assertEquals(1L, first.getChainSeq());
        assertEquals(2L, second.getChainSeq());
        assertEquals(first.getRowHash(), second.getPrevHash());
        assertNotEquals(first.getRowHash(), second.getRowHash());
        assertTrue(Boolean.TRUE.equals(verifyChain().get("valid")));
        assertEquals(3, verifyChain().get("checkedRows"));
    }

    @Test
    void mysqlReadsChainTailWithoutAggregateSubquery() {
        record("first");

        verify(mapper).selectLastForUpdateMysql(anyLong());
        verify(mapper, never()).selectLastForUpdate(anyLong());
    }

    @Test
    void dispatchesDmGenesisInsert() {
        ArchiveAuditService dm = new ArchiveAuditService(mapper, new ArchiveDatabaseDialect("dm"),
                SECRET, new ArchiveCryptoService("legacy"));

        dm.record("auditor", "SYS", "UPDATE", null, "dm", null, true, null);

        verify(mapper).insertGenesisDm(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
        verify(mapper, never()).insertGenesisMysql(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
        verify(mapper).selectLastForUpdate(anyLong());
        verify(mapper, never()).selectLastForUpdateMysql(anyLong());
    }

    @Test
    void dispatchesKingbaseGenesisInsert() {
        ArchiveAuditService kingbase = new ArchiveAuditService(mapper, new ArchiveDatabaseDialect("kingbase"),
                SECRET, new ArchiveCryptoService("legacy"));

        kingbase.record("auditor", "SYS", "UPDATE", null, "kingbase", null, true, null);

        verify(mapper).insertGenesisKingbase(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
        verify(mapper, never()).insertGenesisMysql(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(LocalDateTime.class));
    }

    @Test
    void detectsModifiedBusinessField() {
        record("first");
        ArAuditLogChain second = record("second");
        second.setDescription("tampered");

        var result = verifyChain();

        assertFalse(Boolean.TRUE.equals(result.get("valid")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("行哈希不匹配")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("数字签名不匹配")));
    }

    @Test
    void detectsNullChangedToEmptyString() {
        ArAuditLogChain row = service.record("auditor", "SYS", "UPDATE", null, null, null, true, null);
        row.setTarget("");

        var result = verifyChain();

        assertFalse(Boolean.TRUE.equals(result.get("valid")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("行哈希不匹配")));
    }

    @Test
    void detectsDeletedMiddleRow() {
        record("first");
        record("second");
        rows.removeIf(row -> row.getChainSeq() == 1);

        var result = verifyChain();

        assertFalse(Boolean.TRUE.equals(result.get("valid")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("链序号不连续或缺失")));
    }

    @Test
    void detectsDifferentSigningSecret() {
        record("first");
        ArchiveAuditService other = new ArchiveAuditService(mapper, database, "another-audit-secret-0123456789abcdef",
                new ArchiveCryptoService("legacy"));

        var result = other.verify();

        assertFalse(Boolean.TRUE.equals(result.get("valid")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("数字签名不匹配")));
    }

    @Test
    void mixedLegacyAndSmChainVerifiesAfterModeSwitch() {
        ArAuditLogChain first = record("legacy");
        ArchiveAuditService dual = new ArchiveAuditService(mapper, database, SECRET, new ArchiveCryptoService("dual"));
        ArAuditLogChain second = dual.record("auditor", "SYS", "UPDATE", "POST /test", "dual",
                "127.0.0.1", true, null);
        ArchiveAuditService sm = new ArchiveAuditService(mapper, database, SECRET, new ArchiveCryptoService("sm"));
        ArAuditLogChain third = sm.record("auditor", "SYS", "UPDATE", "POST /test", "sm",
                "127.0.0.1", true, null);

        assertEquals(ArchiveCryptoService.SHA256, first.getHashAlgorithm());
        assertEquals(ArchiveCryptoService.SM3, second.getHashAlgorithm());
        assertEquals(ArchiveCryptoService.SM3, third.getHashAlgorithm());
        assertEquals(first.getRowHash(), second.getPrevHash());
        assertEquals(second.getRowHash(), third.getPrevHash());
        assertTrue(Boolean.TRUE.equals(dual.verify().get("valid")));
        assertTrue(Boolean.TRUE.equals(sm.verify().get("valid")));
    }

    @Test
    void detectsHashAlgorithmFieldTampering() {
        ArchiveAuditService dual = new ArchiveAuditService(mapper, database, SECRET, new ArchiveCryptoService("dual"));
        ArAuditLogChain row = dual.record("auditor", "SYS", "UPDATE", "POST /test", "sm3",
                "127.0.0.1", true, null);
        row.setHashAlgorithm(ArchiveCryptoService.SHA256);

        var result = dual.verify();

        assertFalse(Boolean.TRUE.equals(result.get("valid")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("行哈希不匹配")));
        assertTrue(((List<?>) result.get("issues")).stream().anyMatch(issue -> issue.toString().contains("数字签名不匹配")));
    }

    private ArAuditLogChain record(String description) {
        return service.record("auditor", "SYS", "UPDATE", "POST /test", description, "127.0.0.1", true, null);
    }

    private java.util.Map<String, Object> verifyChain() {
        return service.verify();
    }
}
