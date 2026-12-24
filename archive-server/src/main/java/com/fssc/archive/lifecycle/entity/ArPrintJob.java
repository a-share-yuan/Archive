package com.fssc.archive.lifecycle.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 档案打印留痕.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_print_job")
public class ArPrintJob implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 打印批次号 */
    @TableField("print_no")
    private String printNo;

    /** BILL_COVER/VOUCHER/ARCHIVE_COVER/FASCICLE_LIST/INVOICE_LIST */
    @TableField("print_type")
    private String printType;

    /** 档案卷ID */
    @TableField("archive_id")
    private Long archiveId;

    /** 分册ID */
    @TableField("fascicle_id")
    private Long fascicleId;

    /** 提交单ID */
    @TableField("submission_id")
    private Long submissionId;

    /** 模板编码 */
    @TableField("template_code")
    private String templateCode;

    /** 份数 */
    @TableField("copies")
    private Integer copies;

    /** 套打数据快照JSON */
    @TableField("content_json")
    private String contentJson;

    /** 打印时间(LocalDateTime) */
    @TableField("printed_at")
    private LocalDateTime printedAt;

    /** 经办人 */
    @TableField("operator_id")
    private Long operatorId;
}
