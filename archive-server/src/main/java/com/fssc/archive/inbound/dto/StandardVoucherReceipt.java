package com.fssc.archive.inbound.dto;

/**
 * 电子凭证入站回执。
 *
 * @param duplicate     是否为幂等重推（同一凭证唯一号已存在）
 * @param dedupStatus   查重结论：NORMAL / SUSPECT / CONFIRMED（SUSPECT 表示疑似重复归档，需人工确认）
 * @param dedupMessage  查重说明（冲突票号与对方凭证号），无冲突为 null
 */
public record StandardVoucherReceipt(
        Long id,
        String kind,
        String voucherUniqueNo,
        String voucherNo,
        Long voucherId,
        String parseStatus,
        String parseMessage,
        boolean duplicate,
        String dedupStatus,
        String dedupMessage) {

    /** 兼容既有调用方：不带查重结论时按 NORMAL 处理。 */
    public StandardVoucherReceipt(Long id, String kind, String voucherUniqueNo, String voucherNo,
                                  Long voucherId, String parseStatus, String parseMessage, boolean duplicate) {
        this(id, kind, voucherUniqueNo, voucherNo, voucherId, parseStatus, parseMessage, duplicate,
                "NORMAL", null);
    }
}
