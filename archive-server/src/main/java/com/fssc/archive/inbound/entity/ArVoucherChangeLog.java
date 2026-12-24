package com.fssc.archive.inbound.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 票面字段级变更留痕（追加式哈希链）。
 *
 * <p>为什么需要它：{@code ar_standard_voucher}/{@code ar_einvoice} 只保存最终值，
 * 文件哈希只能证明「文件没被换」，证明不了「票面金额/税号没被改」。
 * 本表把每一次字段变化按 old→new 落行，并用 prev_hash/row_hash 串成单张凭证内的哈希链，
 * 删一行或改一行都会断链——这是归档后防篡改的实证材料，也是 79 号令「内容完整」的落地证据。</p>
 *
 * <p>列级字段记录 inv_column/old_val/new_val，并附变更原因与哈希链字段。</p>
 */
@Data
@TableName("ar_voucher_change_log")
public class ArVoucherChangeLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** STANDARD_VOUCHER / EINVOICE */
    @TableField("biz_type")
    private String bizType;

    @TableField("biz_id")
    private Long bizId;

    /** 同一凭证内从 1 递增 */
    @TableField("change_seq")
    private Long changeSeq;

    /** Java 属性名，如 amountInclTax */
    @TableField("field_name")
    private String fieldName;

    /** 中文字段名，前端直接展示 */
    @TableField("field_label")
    private String fieldLabel;

    @TableField("old_value")
    private String oldValue;

    @TableField("new_value")
    private String newValue;

    @TableField("change_reason")
    private String changeReason;

    @TableField("changed_by")
    private Long changedBy;

    @TableField("changed_by_name")
    private String changedByName;

    @TableField("changed_at")
    private LocalDateTime changedAt;

    @TableField("hash_algorithm")
    private String hashAlgorithm;

    @TableField("prev_hash")
    private String prevHash;

    @TableField("row_hash")
    private String rowHash;
}
