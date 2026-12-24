package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.fournature.entity.ArFourNatureCheck;
import com.fssc.archive.fournature.service.FourNatureCheckService;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;
import com.fssc.archive.lifecycle.service.ArchiveIntakeService;

class AutoArchiveServiceTest {

    private final ArSubmissionMapper submissions = mock(ArSubmissionMapper.class);
    private final ArStandardVoucherMapper vouchers = mock(ArStandardVoucherMapper.class);
    private final OpArchiveMapper archives = mock(OpArchiveMapper.class);
    private final OpArchiveItemMapper items = mock(OpArchiveItemMapper.class);
    private final ArchiveService archiveService = mock(ArchiveService.class);
    private final ArchiveIntakeService intakeService = mock(ArchiveIntakeService.class);
    private final ArchiveLocalFileService files = mock(ArchiveLocalFileService.class);
    private final FourNatureCheckService checks = mock(FourNatureCheckService.class);
    private final AutoArchiveService service = new AutoArchiveService(submissions, vouchers, archives,
            items, archiveService, intakeService, files, checks);

    @Test
    void repeatedStandardVoucherEventReusesExistingVolumeAndCheck() {
        ArStandardVoucher voucher = new ArStandardVoucher();
        voucher.setId(11L);
        voucher.setArchiveId(88L);
        ArFourNatureCheck latest = new ArFourNatureCheck();
        when(vouchers.selectById(11L)).thenReturn(voucher);
        when(checks.latest(88L)).thenReturn(latest);

        assertEquals(latest, service.process(AutoArchiveService.STANDARD_VOUCHER, 11L));

        verify(archiveService, never()).createArchive(any(), any(), any(Integer.class), any(), any(Integer.class), any());
    }

    @Test
    void checkedSubmissionConvertsAndRunsAutoCheck() {
        ArSubmission submission = new ArSubmission();
        submission.setId(12L);
        submission.setStatus("CHECKED");
        ArFourNatureCheck result = new ArFourNatureCheck();
        when(submissions.selectById(12L)).thenReturn(submission);
        when(intakeService.convertToArchive(12L)).thenReturn(89L);
        when(checks.check(89L, "AUTO_ARCHIVE", "system")).thenReturn(result);

        assertEquals(result, service.process(AutoArchiveService.SUBMISSION, 12L));
    }

    @Test
    void uncheckedSubmissionIsNotConverted() {
        ArSubmission submission = new ArSubmission();
        submission.setStatus("RECEIVED");
        when(submissions.selectById(12L)).thenReturn(submission);

        assertNull(service.process(AutoArchiveService.SUBMISSION, 12L));

        verify(intakeService, never()).convertToArchive(any());
        verify(checks, never()).check(any(), any(), any());
    }

    @Test
    void firstStandardVoucherCreatesOneVolumeAndLinksItBack() {
        ArStandardVoucher voucher = new ArStandardVoucher();
        voucher.setId(11L);
        voucher.setVoucherKind("DIGITAL_INVOICE");
        voucher.setVoucherUniqueNo("FAILED-" + "a".repeat(64));
        voucher.setVoucherNo(null);
        voucher.setRawXml("<xbrli:xbrli/>");
        voucher.setIssueDate(LocalDate.of(2026, 11, 27));
        OpArchive archive = new OpArchive();
        archive.setId(90L);
        when(vouchers.selectById(11L)).thenReturn(voucher);
        when(archiveService.createArchive(11L, "VOUCHER", 2026, "2026-11", 30, "ELECTRONIC")).thenReturn(90L);
        when(archives.selectById(90L)).thenReturn(archive);
        org.mockito.Mockito.doAnswer(invocation -> {
            com.fssc.archive.document.entity.OpArchiveItem item = invocation.getArgument(0);
            item.setId(91L);
            return 1;
        }).when(items).insert(any(com.fssc.archive.document.entity.OpArchiveItem.class));

        service.process(AutoArchiveService.STANDARD_VOUCHER, 11L);

        assertEquals(90L, voucher.getArchiveId());
        assertEquals(64, archive.getRefNo().length());
        assertEquals(voucher.getVoucherUniqueNo(), archive.getTitle());
        verify(items).insert(any(com.fssc.archive.document.entity.OpArchiveItem.class));
        verify(files).importText(90L, 91L, "digital_invoice-11.xml", "<xbrli:xbrli/>");
        verify(vouchers).updateById(voucher);
        verify(checks).check(90L, "AUTO_ARCHIVE", "system");
    }
}
