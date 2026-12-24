package com.fssc.archive.inbound.entity;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("ar_standard_voucher")
public class ArStandardVoucher implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    @TableField("voucher_kind")
    private String voucherKind;

    @TableField("voucher_unique_no")
    private String voucherUniqueNo;

    @TableField("accounting_voucher_no")
    private String accountingVoucherNo;

    @TableField("voucher_no")
    private String voucherNo;

    @TableField("voucher_id")
    private Long voucherId;

    @TableField("issue_date")
    private LocalDate issueDate;

    private BigDecimal amount;
    @TableField("tax_amount")
    private BigDecimal taxAmount;
    private String currency;

    @TableField("seller_name")
    private String sellerName;
    @TableField("seller_tin")
    private String sellerTin;
    @TableField("buyer_name")
    private String buyerName;
    @TableField("buyer_tin")
    private String buyerTin;

    @TableField("source_file_id")
    private String sourceFileId;
    @TableField("content_hash")
    private String contentHash;
    @TableField("archive_id")
    private Long archiveId;
    @TableField("submission_id")
    private Long submissionId;
    @TableField("channel_code")
    private String channelCode;
    @TableField("raw_xml")
    private String rawXml;

    @TableField("parse_status")
    private String parseStatus;
    @TableField("parse_message")
    private String parseMessage;
    @TableField("verify_status")
    private String verifyStatus;
    @TableField("verify_message")
    private String verifyMessage;

    /** 查重结论：NORMAL / SUSPECT（疑似重复票）/ CONFIRMED（人工确认非重复）。 */
    @TableField("dedup_status")
    private String dedupStatus;

    /** 命中冲突的另一行主键（同票面、不同凭证时指向已存在那一行）。 */
    @TableField("dedup_hit_id")
    private Long dedupHitId;

    @TableField("dedup_message")
    private String dedupMessage;

    @TableField("dedup_checked_at")
    private LocalDateTime dedupCheckedAt;

    /** 票面/入账一致性：UNCHECKED / MATCH / DIFF / CONFIRMED。 */
    @TableField("reconcile_status")
    private String reconcileStatus;

    @TableField("reconcile_checked_at")
    private LocalDateTime reconcileCheckedAt;

    @TableField("created_by")
    private Long createdBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("update_time")
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
