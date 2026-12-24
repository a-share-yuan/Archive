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
 * 79号令政策判定留痕.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_policy_check")
public class ArPolicyCheck implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 档案卷ID */
    @TableField("archive_id")
    private Long archiveId;

    /** 提交单ID */
    @TableField("submission_id")
    private Long submissionId;

    /** PRE_2014/FULL_YEAR/ELECTRONIC_ART8/ELECTRONIC_ART9 */
    @TableField("rule_code")
    private String ruleCode;

    /** 是否命中 */
    @TableField("matched")
    private Integer matched;

    /** 判定依据JSON */
    @TableField("evidence_json")
    private String evidenceJson;

    /** 判定时间(LocalDateTime) */
    @TableField("check_time")
    private LocalDateTime checkTime;
}
