package com.fssc.archive.voucher.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record StandardVoucherTraceVO(
        Long id,
        String kind,
        String kindLabel,
        String voucherUniqueNo,
        String voucherNo,
        Long voucherId,
        LocalDate issueDate,
        BigDecimal amount,
        BigDecimal taxAmount,
        String sellerName,
        String sellerTin,
        String buyerName,
        String buyerTin,
        String contentHash,
        String parseStatus,
        String parseMessage,
        String verifyStatus,
        LocalDateTime createdAt) {
}
