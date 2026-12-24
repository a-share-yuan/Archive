package com.fssc.archive.document.dto;

import java.time.LocalDate;
import java.util.List;

public record ManualArchiveRequest(
        String title,
        String archiveType,
        String carrierType,
        Integer archiveYear,
        String archivePeriod,
        Integer retentionPeriod,
        String paperLocation,
        Long paperBoxId,
        String remark,
        List<ManualItem> items
) {
    public record ManualItem(
            String title,
            String billNo,
            String voucherNo,
            LocalDate itemDate,
            Integer pageFrom,
            Integer pageCount,
            String remark
    ) {
    }
}
