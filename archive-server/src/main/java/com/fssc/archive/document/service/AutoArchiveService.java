package com.fssc.archive.document.service;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.fournature.entity.ArFourNatureCheck;
import com.fssc.archive.fournature.service.FourNatureCheckService;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;
import com.fssc.archive.lifecycle.service.ArchiveIntakeService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AutoArchiveService {

    public static final String SUBMISSION = "SUBMISSION";
    public static final String STANDARD_VOUCHER = "STANDARD_VOUCHER";
    public static final String AUTO_TRIGGER = "AUTO_ARCHIVE";

    private final ArSubmissionMapper submissionMapper;
    private final ArStandardVoucherMapper standardVoucherMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper itemMapper;
    private final ArchiveService archiveService;
    private final ArchiveIntakeService intakeService;
    private final ArchiveLocalFileService localFileService;
    private final FourNatureCheckService fourNatureCheckService;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ArFourNatureCheck process(String sourceType, Long sourceId) {
        if (SUBMISSION.equals(sourceType)) {
            return processSubmission(sourceId);
        }
        if (STANDARD_VOUCHER.equals(sourceType)) {
            return processStandardVoucher(sourceId);
        }
        throw new IllegalArgumentException("不支持的自动归档来源：" + sourceType);
    }

    private ArFourNatureCheck processSubmission(Long submissionId) {
        ArSubmission submission = submissionMapper.selectById(submissionId);
        if (submission == null || !"CHECKED".equals(submission.getStatus())) {
            return null;
        }
        Long archiveId = intakeService.convertToArchive(submissionId);
        return fourNatureCheckService.check(archiveId, AUTO_TRIGGER, "system");
    }

    private ArFourNatureCheck processStandardVoucher(Long voucherId) {
        ArStandardVoucher voucher = standardVoucherMapper.selectById(voucherId);
        if (voucher == null) {
            return null;
        }
        if (voucher.getArchiveId() != null) {
            return fourNatureCheckService.latest(voucher.getArchiveId());
        }

        LocalDate issueDate = voucher.getIssueDate() == null ? LocalDate.now() : voucher.getIssueDate();
        int year = issueDate.getYear();
        String period = String.format("%04d-%02d", year, issueDate.getMonthValue());
        Long archiveId = archiveService.createArchive(voucher.getId(), "VOUCHER", year, period,
                30, "ELECTRONIC");

        OpArchive archive = archiveMapper.selectById(archiveId);
        String sourceNo = voucher.getVoucherNo() == null || voucher.getVoucherNo().isBlank()
                ? voucher.getVoucherUniqueNo() : voucher.getVoucherNo();
        archive.setRefNo(sourceNo.substring(0, Math.min(sourceNo.length(), 64)));
        archive.setTitle(sourceNo);
        archive.setVoucherId(voucher.getVoucherId());
        archive.setPeriodYear(year);
        archive.setPeriodMonth(issueDate.getMonthValue());
        archive.setPolicyMode("ELECTRONIC_ONLY");
        archive.setLifecycleStage("SUBMITTED");
        archiveMapper.updateById(archive);

        OpArchiveItem item = new OpArchiveItem();
        item.setArchiveId(archiveId);
        item.setSeqNo(1);
        item.setArchiveNo(archiveService.itemArchiveNo(archive, 1));
        item.setBillType(STANDARD_VOUCHER);
        item.setBillId(voucher.getId());
        item.setBillNo(sourceNo.substring(0, Math.min(sourceNo.length(), 64)));
        item.setVoucherNo(voucher.getVoucherNo());
        item.setItemDate(issueDate);
        item.setTitle(archive.getTitle());
        item.setAmount(voucher.getAmount());
        item.setCompanyId(archive.getCompanyId());
        item.setCreateTime(LocalDateTime.now());
        item.setUpdateTime(LocalDateTime.now());
        itemMapper.insert(item);

        String fileName = voucher.getVoucherKind().toLowerCase() + "-" + voucher.getId() + ".xml";
        localFileService.importText(archiveId, item.getId(), fileName, voucher.getRawXml());
        voucher.setArchiveId(archiveId);
        standardVoucherMapper.updateById(voucher);
        return fourNatureCheckService.check(archiveId, AUTO_TRIGGER, "system");
    }
}
