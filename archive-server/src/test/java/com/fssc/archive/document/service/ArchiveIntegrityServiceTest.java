package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.trust.TimestampService;
import com.fssc.archive.trust.TimestampService.TimestampResult;

class ArchiveIntegrityServiceTest {

    @Test
    void fileIdParsingIgnoresLocalAttachmentsAndMalformedValues() {
        List<Long> ids = ArchiveIntegrityService.parseIdList(
                "[1, local:2, 3;invalid,999999999999999999999999,1]");

        assertEquals(List.of(1L, 3L, 1L), ids);
    }

    @Test
    void applyTimestampPersistsVerifiedTokenAndMetadata() {
        TimestampService timestamps = mock(TimestampService.class);
        OpArchiveMapper archives = mock(OpArchiveMapper.class);
        ArchiveIntegrityService service = new ArchiveIntegrityService(
                mock(AccountingSystemPort.class), mock(ArchiveAttachmentMapper.class), archives, timestamps,
                new ArchiveCryptoService("legacy"));
        OpArchive archive = new OpArchive();
        archive.setId(8L);
        archive.setIntegrityHash("snapshot-hash");
        LocalDateTime issuedAt = LocalDateTime.of(2026, 11, 27, 10, 30);
        byte[] token = {1, 2, 3};
        when(timestamps.timestamp("snapshot-hash")).thenReturn(
                new TimestampResult(TimestampService.VERIFIED, "12345", issuedAt, token, "verified"));

        service.applyTimestamp(archive);

        assertEquals(TimestampService.VERIFIED, archive.getTsaStatus());
        assertEquals("12345", archive.getTsaSerialNumber());
        assertEquals(issuedAt, archive.getTsaIssuedAt());
        assertEquals(token, archive.getTsaToken());
        assertEquals("verified", archive.getTsaMessage());
        verify(archives).updateById(archive);
    }

    @Test
    void applyTimestampFailureClearsStaleTokenAndMetadata() {
        TimestampService timestamps = mock(TimestampService.class);
        ArchiveIntegrityService service = new ArchiveIntegrityService(mock(AccountingSystemPort.class),
                mock(ArchiveAttachmentMapper.class), mock(OpArchiveMapper.class), timestamps,
                new ArchiveCryptoService("legacy"));
        OpArchive archive = new OpArchive();
        archive.setId(8L);
        archive.setIntegrityHash("snapshot-hash");
        archive.setTsaSerialNumber("old-serial");
        archive.setTsaIssuedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        archive.setTsaToken(new byte[] {1});
        when(timestamps.timestamp("snapshot-hash")).thenReturn(
                new TimestampResult(TimestampService.UNAVAILABLE, null, null, null, "TSA unavailable"));

        service.applyTimestamp(archive);

        assertEquals(TimestampService.UNAVAILABLE, archive.getTsaStatus());
        assertNull(archive.getTsaSerialNumber());
        assertNull(archive.getTsaIssuedAt());
        assertNull(archive.getTsaToken());
        assertEquals("TSA unavailable", archive.getTsaMessage());
    }

    @Test
    void legacySnapshotMatchesFixedMd5Vector() {
        assertEquals("7ab52e04b73ff1ea1e029cc5abe6ee97", service("legacy").snapshot(archive()));
    }

    @Test
    void dualSnapshotUsesSm3AndStillAcceptsHistoricalMd5() {
        ArchiveIntegrityService service = service("dual");
        OpArchive archive = archive();

        assertEquals("18a19736404be7dfd98495959d547bca544db1a09b25fa9ac91219df63ec859d",
                service.snapshot(archive));
        assertTrue(service.matches(archive, "7ab52e04b73ff1ea1e029cc5abe6ee97"));
        assertTrue(service.matches(archive, "18A19736404BE7DFD98495959D547BCA544DB1A09B25FA9AC91219DF63EC859D"));
    }

    @Test
    void smModeRejectsHistoricalMd5() {
        OpArchive archive = archive();

        assertFalse(service("sm").matches(archive, "7ab52e04b73ff1ea1e029cc5abe6ee97"));
    }

    @Test
    void tamperedArchiveFailsBothAlgorithms() {
        for (String mode : List.of("dual", "sm")) {
            ArchiveIntegrityService service = service(mode);
            OpArchive archive = archive();
            String stored = service.snapshot(archive);
            archive.setArchiveNo("AR-2026-9999");

            assertFalse(service.matches(archive, stored));
        }
    }

    private static ArchiveIntegrityService service(String mode) {
        AccountingSystemPort accounting = mock(AccountingSystemPort.class);
        ArchiveAttachmentMapper attachments = mock(ArchiveAttachmentMapper.class);
        when(accounting.getFileDigests(any(), any())).thenReturn(Map.of());
        when(attachments.selectList(any())).thenReturn(List.of());
        return new ArchiveIntegrityService(accounting, attachments, mock(OpArchiveMapper.class),
                mock(TimestampService.class), new ArchiveCryptoService(mode));
    }

    private static OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setId(8L);
        archive.setArchiveNo("AR-2026-0008");
        archive.setArchiveCode("AC-2026-008");
        archive.setArchiveType("VOUCHER");
        archive.setRefId(10L);
        archive.setBillId(11L);
        archive.setVoucherId(12L);
        archive.setRefNo("REF-008");
        archive.setArchiveYear(2026);
        archive.setArchivePeriod("2026-11");
        return archive;
    }
}
