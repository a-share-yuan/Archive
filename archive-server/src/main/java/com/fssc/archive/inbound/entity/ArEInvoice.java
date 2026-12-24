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

/**
 * 数电票结构化要素（电子凭证会计数据标准）。
 *
 * <p>XML 解析后落库，审计/税务可机读并按凭证号穿透；原始 XML 一并保留作证据。</p>
 */
@Data
@TableName("ar_einvoice")
public class ArEInvoice implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    @TableField("invoice_no")
    private String invoiceNo;

    @TableField("invoice_code")
    private String invoiceCode;

    @TableField("invoice_date")
    private LocalDate invoiceDate;

    @TableField("invoice_type")
    private String invoiceType;

    @TableField("seller_name")
    private String sellerName;

    @TableField("seller_tax_no")
    private String sellerTaxNo;

    @TableField("buyer_name")
    private String buyerName;

    @TableField("buyer_tax_no")
    private String buyerTaxNo;

    @TableField("amount_excl_tax")
    private BigDecimal amountExclTax;

    @TableField("tax_amount")
    private BigDecimal taxAmount;

    @TableField("amount_incl_tax")
    private BigDecimal amountInclTax;

    @TableField("total_amount")
    private BigDecimal totalAmount;

    @TableField("check_code")
    private String checkCode;

    @TableField("invoice_file_id")
    private String invoiceFileId;

    @TableField("content_hash")
    private String contentHash;

    @TableField("voucher_no")
    private String voucherNo;

    @TableField("voucher_id")
    private Long voucherId;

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

    /** 查重结论：NORMAL / SUSPECT / CONFIRMED。 */
    @TableField("dedup_status")
    private String dedupStatus;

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
