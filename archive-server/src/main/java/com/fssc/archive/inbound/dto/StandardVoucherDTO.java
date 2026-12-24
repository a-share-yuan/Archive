package com.fssc.archive.inbound.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import lombok.Builder;

@Builder
public record StandardVoucherDTO(
        String voucherUniqueNo,
        String voucherNo,
        LocalDate issueDate,
        BigDecimal amount,
        BigDecimal taxAmount,
        String currency,
        String sellerName,
        String sellerTin,
        String buyerName,
        String buyerTin) {
}
