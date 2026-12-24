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
 * 票面 / 入账一致性比对结果（每张凭证 × 每条规则一行）。
 *
 * <p>「票面」指电子凭证结构化要素（金额、开票日期、票号…），
 * 「入账」指会计系统返回的凭证摘要（金额、会计期间）。
 * 任一条规则 DIFF 且未经人工确认，归档闸不放行——避免「票面 1 万、凭证 10 万」被静默归档。</p>
 *
 * <p>规则结果以最新一次运行为准（唯一键覆盖），人工处理结论单独记在 handled_* 上，
 * 重跑比对不会抹掉「已确认差异」的处置痕迹。</p>
 */
@Data
@TableName("ar_voucher_reconcile")
public class ArVoucherReconcile implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    @TableField("biz_type")
    private String bizType;

    @TableField("biz_id")
    private Long bizId;

    /** VOUCHER_EXISTS / AMOUNT_MATCH / PERIOD_MATCH */
    @TableField("rule_code")
    private String ruleCode;

    @TableField("rule_name")
    private String ruleName;

    @TableField("expected_value")
    private String expectedValue;

    @TableField("actual_value")
    private String actualValue;

    /** PASS / DIFF / SKIP */
    private String status;

    private String message;

    @TableField("checked_at")
    private LocalDateTime checkedAt;

    /** PENDING / CONFIRMED / IGNORED */
    @TableField("handled_status")
    private String handledStatus;

    @TableField("handled_by")
    private Long handledBy;

    @TableField("handled_at")
    private LocalDateTime handledAt;

    @TableField("handle_remark")
    private String handleRemark;
}
