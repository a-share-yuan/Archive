package com.fssc.archive.fournature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.service.ArchiveIntegrityService;
import com.fssc.archive.fournature.entity.ArFourNatureCheck;
import com.fssc.archive.fournature.mapper.ArFourNatureCheckMapper;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.fssc.archive.trust.ArchiveSignatureService;
import com.fssc.archive.trust.ArchiveSignatureService.SignatureResult;
import com.fssc.archive.trust.TimestampService;

class FourNatureTrustServiceTest {

    @TempDir
    Path tempDir;

    private OpArchiveMapper archiveMapper;
    private ArchiveIntegrityService integrityService;
    private ArFourNatureCheckMapper checkMapper;
    private ArStandardVoucherMapper standardVoucherMapper;
    private ArchiveSignatureService signatureService;
    private ArArchiveBoxMapper boxMapper;
    private ArShelfMapper shelfMapper;
    private FourNatureCheckService service;
    private OpArchive archive;

    @BeforeEach
    void setUp() throws Exception {
        archiveMapper = mock(OpArchiveMapper.class);
        OpArchiveItemMapper itemMapper = mock(OpArchiveItemMapper.class);
        ArchiveAttachmentMapper attachmentMapper = mock(ArchiveAttachmentMapper.class);
        ArFourNatureCheckMapper checkMapper = mock(ArFourNatureCheckMapper.class);
        standardVoucherMapper = mock(ArStandardVoucherMapper.class);
        integrityService = mock(ArchiveIntegrityService.class);
        signatureService = mock(ArchiveSignatureService.class);
        boxMapper = mock(ArArchiveBoxMapper.class);
        shelfMapper = mock(ArShelfMapper.class);
        service = new FourNatureCheckService(archiveMapper, itemMapper, attachmentMapper,
                integrityService, checkMapper, mock(ArEInvoiceMapper.class), standardVoucherMapper,
                mock(AccountingSystemPort.class), signatureService, boxMapper, shelfMapper);
        ReflectionTestUtils.setField(service, "evidenceDir", tempDir.toString());
        ReflectionTestUtils.setField(service, "localFilesDir", tempDir.toString());
        archive = new OpArchive();
        archive.setId(8L);
        archive.setArchiveNo("AR-2026-008");
        archive.setArchiveType("BILL");
        archive.setArchiveYear(2026);
        archive.setArchivePeriod("2026-11");
        archive.setArchiveStatus("ARCHIVING");
        archive.setCarrierType("ELECTRONIC");
        archive.setTenantId(1L);
        archive.setRefNo("BILL-TRUST-008");
        archive.setIntegrityHash("fixed-hash");
        archive.setIntegrityStatus("VERIFIED");
        archive.setTsaSerialNumber("ABC123");
        archive.setTsaIssuedAt(LocalDateTime.of(2026, 11, 27, 10, 30));
        when(archiveMapper.selectById(8L)).thenReturn(archive);
        when(integrityService.snapshot(archive)).thenReturn("fixed-hash");
        OpArchiveItem item = new OpArchiveItem();
        item.setArchiveId(8L);
        item.setSeqNo(1);
        when(itemMapper.selectList(any())).thenReturn(List.of(item));
        when(attachmentMapper.selectList(any())).thenReturn(List.of());
    }

    @Test
    void verifiedSignatureMakesAuthenticityPassAndReportContainsTimestamp() throws Exception {
        when(signatureService.verify(any(), any())).thenReturn(new SignatureResult(
                ArchiveSignatureService.PASS, "签名与证书链通过"));
        archive.setTsaStatus(TimestampService.VERIFIED);

        ArFourNatureCheck result = service.check(8L, "ARCHIVE_GATE", "tester");

        assertEquals(ArFourNatureCheck.PASS, result.getAuthenticityStatus());
        Path reportFile;
        try (var reports = Files.list(tempDir.resolve("four-nature"))) {
            reportFile = reports.findFirst().orElseThrow();
        }
        String report = Files.readString(reportFile);
        assertTrue(report.contains("ABC123"));
        assertTrue(report.contains("2026-11-27 10:30:00"));
        assertTrue(report.contains("电子签名"));
    }

    @Test
    void unsignedSignatureKeepsAuthenticityWarn() {
        when(signatureService.verify(any(), any())).thenReturn(new SignatureResult(
                ArchiveSignatureService.WARN, "未发现 PDF/OFD 载体"));
        archive.setTsaStatus(TimestampService.NOT_CONFIGURED);

        ArFourNatureCheck result = service.check(8L, "MANUAL", "tester");

        assertEquals(ArFourNatureCheck.WARN, result.getAuthenticityStatus());
    }

    @Test
    void failedStandardVoucherParseBlocksAuthenticity() {
        archive.setRefId(21L);
        archive.setTsaStatus(TimestampService.NOT_CONFIGURED);
        ArStandardVoucher voucher = new ArStandardVoucher();
        voucher.setParseStatus("FAILED");
        voucher.setParseMessage("凭证根元素不合法");
        when(standardVoucherMapper.selectById(21L)).thenReturn(voucher);
        when(signatureService.verify(any(), any())).thenReturn(new SignatureResult(
                ArchiveSignatureService.WARN, "未发现 PDF/OFD 载体"));

        ArFourNatureCheck result = service.check(8L, "AUTO_ARCHIVE", "system");

        assertEquals(ArFourNatureCheck.FAIL, result.getAuthenticityStatus());
        assertEquals(ArFourNatureCheck.FAIL, result.getOverallStatus());
        assertTrue(result.getAuthenticityDetail().contains("凭证根元素不合法"));
    }

    @Test
    void paperArchiveShelvedInBoxPassesUsability() {
        archive.setCarrierType("PAPER");
        archive.setPaperLocation(null);
        archive.setBoxId(51L);
        ArArchiveBox box = new ArArchiveBox();
        box.setId(51L);
        box.setBoxNo("BX-2026-001");
        box.setShelfId(9L);
        box.setShelfCode("A-01-01");
        when(boxMapper.selectById(51L)).thenReturn(box);
        ArShelf shelf = new ArShelf();
        shelf.setId(9L);
        shelf.setAreaName("一号库房");
        shelf.setShelfCode("A-01-01");
        when(shelfMapper.selectById(9L)).thenReturn(shelf);
        when(signatureService.verify(any(), any())).thenReturn(new SignatureResult(
                ArchiveSignatureService.WARN, "未发现 PDF/OFD 载体"));
        archive.setTsaStatus(TimestampService.NOT_CONFIGURED);

        ArFourNatureCheck result = service.check(8L, "MANUAL", "tester");

        assertEquals(ArFourNatureCheck.PASS, result.getUsabilityStatus());
        assertTrue(result.getUsabilityDetail().contains("一号库房"));
        assertTrue(result.getUsabilityDetail().contains("档案盒 BX-2026-001"));
    }

    @Test
    void paperArchiveWithoutAnyLocationKeepsUsabilityWarn() {
        archive.setCarrierType("PAPER");
        archive.setPaperLocation(null);
        archive.setBoxId(null);
        when(signatureService.verify(any(), any())).thenReturn(new SignatureResult(
                ArchiveSignatureService.WARN, "未发现 PDF/OFD 载体"));
        archive.setTsaStatus(TimestampService.NOT_CONFIGURED);

        ArFourNatureCheck result = service.check(8L, "MANUAL", "tester");

        assertEquals(ArFourNatureCheck.WARN, result.getUsabilityStatus());
        assertTrue(result.getUsabilityDetail().contains("实物位置未登记"));
    }

    @Test
    void failedSignatureBlocksEvenDuringPreArchiveCheck() {
        archive.setIntegrityHash(null);
        archive.setTsaStatus(TimestampService.UNAVAILABLE);
        when(signatureService.verify(any(), any())).thenReturn(new SignatureResult(
                ArchiveSignatureService.FAIL, "签名内容不匹配"));

        ArFourNatureCheck result = service.check(8L, "MANUAL", "tester");

        assertEquals(ArFourNatureCheck.FAIL, result.getAuthenticityStatus());
        assertEquals(ArFourNatureCheck.FAIL, result.getOverallStatus());
        assertFalse(result.getAuthenticityDetail().contains("预检不判不通过"));
    }
}
