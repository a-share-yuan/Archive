package com.fssc.archive.integration.adapter;

import com.fssc.archive.framework.facade.BillFacade;
import com.fssc.archive.framework.facade.dto.BillArchiveDTO;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.common.core.PageResult;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 单据门面适配器 —— 把 {@link BillFacade} 的调用转到 {@link AccountingSystemPort} 契约。
 *
 * <p>档案域只认 {@code BillFacade} 接口，不认会计系统的 mapper / service，
 * 这样档案系统的代码在"直连"与"远程"两种部署下<b>无需改动一行</b>。
 */
@Component
@RequiredArgsConstructor
public class ArchiveBillFacadeAdapter implements BillFacade {

    private final AccountingSystemPort accounting;

    private static final int SOURCE_BILL_SCAN_LIMIT = 500;

    @Override
    public PageResult<BillArchiveDTO> findPendingArchiveBills(long pageNum, long pageSize,
                                                                String billType, String keyword,
                                                                String archiveStatus) {
        long pn = Math.max(1L, pageNum);
        long ps = Math.max(1L, pageSize);
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String normalizedStatus = archiveStatus == null ? "" : archiveStatus.trim().toUpperCase(Locale.ROOT);
        String normalizedType = billType == null ? "" : billType.trim().toUpperCase(Locale.ROOT);
        List<BillArchiveDTO> all = findPendingBillsForScheduledArchive(SOURCE_BILL_SCAN_LIMIT);
        List<BillArchiveDTO> filtered = new ArrayList<>();
        for (BillArchiveDTO bill : all) {
            String actualStatus = bill.getArchiveStatus() == null || bill.getArchiveStatus().isBlank()
                    ? "UNARCHIVED" : bill.getArchiveStatus().toUpperCase(Locale.ROOT);
            if (!normalizedStatus.isEmpty() && !"ALL".equals(normalizedStatus)
                    && !normalizedStatus.equals(actualStatus)) {
                continue;
            }
            if (!normalizedType.isEmpty()
                    && (bill.getBillType() == null || !normalizedType.equals(bill.getBillType().toUpperCase(Locale.ROOT)))) {
                continue;
            }
            if (!normalizedKeyword.isEmpty() && !matchesKeyword(bill, normalizedKeyword)) {
                continue;
            }
            filtered.add(bill);
        }
        int from = (int) Math.min((pn - 1) * ps, filtered.size());
        int to = (int) Math.min(from + ps, filtered.size());
        return PageResult.of(filtered.subList(from, to), filtered.size(), pn, ps);
    }

    private static boolean matchesKeyword(BillArchiveDTO bill, String keyword) {
        return containsIgnoreCase(bill.getBillNo(), keyword)
                || containsIgnoreCase(bill.getTitle(), keyword)
                || containsIgnoreCase(bill.getVoucherNo(), keyword);
    }

    private static boolean containsIgnoreCase(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }

    @Override
    public BillArchiveDTO findBillForArchive(Long billId) {
        AccountingSystemPort.BillSnapshot snap = accounting.findBillForArchive(currentTenant(), billId);
        if (snap == null) {
            return null;
        }
        BillArchiveDTO dto = new BillArchiveDTO();
        dto.setId(snap.billId());
        dto.setBillNo(snap.billNo());
        dto.setTitle(snap.title());
        dto.setVoucherNo(snap.voucherNo());
        dto.setCompanyId(snap.companyId());
        dto.setTotalAmount(snap.amount());
        dto.setTenantId(currentTenant());
        dto.setPeriodYear(yearOf(snap.period()));
        dto.setPeriodMonth(monthOf(snap.period()));
        dto.setDeliveryStatus(Boolean.TRUE.equals(snap.paperSigned()) ? "SIGNED" : "NOT_REQUIRED");
        return dto;
    }

    @Override
    public BillArchiveDTO findBillByNo(String billNo) {
        if (billNo == null || billNo.isBlank()) {
            return null;
        }
        // 契约层未提供按单号查询，退化为遍历待归档清单（数量有限，可接受）
        for (BillArchiveDTO dto : findPendingBillsForScheduledArchive(500)) {
            if (billNo.equals(dto.getBillNo())) {
                return dto;
            }
        }
        return null;
    }

    @Override
    public void markArchived(Long billId, Long userId, LocalDateTime now) {
        accounting.markBillArchived(currentTenant(), billId);
    }

    @Override
    public List<BillArchiveDTO> findPendingBillsForScheduledArchive(int limit) {
        return accounting.listPendingArchiveBills(currentTenant(), null, limit).stream()
                .map(p -> {
                    BillArchiveDTO dto = new BillArchiveDTO();
                    dto.setId(p.billId());
                    dto.setBillNo(p.billNo());
                    dto.setTitle(p.title());
                    dto.setVoucherNo(p.voucherNo());
                    dto.setCompanyId(p.companyId());
                    dto.setTotalAmount(p.amount());
                    dto.setTenantId(currentTenant());
                    dto.setPeriodYear(yearOf(p.period()));
                    dto.setPeriodMonth(monthOf(p.period()));
                    dto.setDeliveryStatus("SIGNED");
                    return dto;
                })
                .toList();
    }

    @Override
    public List<Long> getAttachFileIdsByBillId(Long billId) {
        return accounting.listBillAttachments(currentTenant(), billId).stream()
                .map(com.fssc.archive.integration.SourceAttachment::fileId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
    }

    private Long currentTenant() {
        return TenantContext.getTenantId();
    }

    private static Integer yearOf(String period) {
        if (period == null || period.length() < 4) {
            return null;
        }
        try {
            return Integer.valueOf(period.substring(0, 4));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer monthOf(String period) {
        if (period == null || period.length() < 7) {
            return null;
        }
        try {
            return Integer.valueOf(period.substring(5, 7));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
