package com.fssc.archive.integration;

import java.math.BigDecimal;

/**
 * 凭证摘要（来自会计系统）。
 *
 * @param voucherId   凭证 ID
 * @param voucherNo   凭证号
 * @param voucherDate 凭证日期
 * @param period      会计期间（YYYY-MM）
 * @param companyId   公司 ID
 * @param billId      来源单据 ID（可空）
 * @param amount      凭证金额
 */
public record VoucherBrief(Long voucherId,
                            String voucherNo,
                            String voucherDate,
                            String period,
                            Long companyId,
                            Long billId,
                            BigDecimal amount) {
}
