package com.fssc.archive.lifecycle.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 统一提交单（FM1-1~FM1-6 + 外部推送六源归一）.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_submission")
public class ArSubmission implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 提交单号 */
    @TableField("submission_no")
    private String submissionNo;

    /** 来源:FM1_1/FM1_2/FM1_3/FM1_4/FM1_5/FM1_6/INBOUND */
    @TableField("source_type")
    private String sourceType;

    /** 外部幂等键 */
    @TableField("external_key")
    private String externalKey;

    /** 外部推送通道编码 */
    @TableField("channel_code")
    private String channelCode;

    /** 业务类型 */
    @TableField("biz_type")
    private String bizType;

    /** 业务主键 */
    @TableField("biz_id")
    private Long bizId;

    /** 业务单号 */
    @TableField("biz_no")
    private String bizNo;

    /** 标题 */
    @TableField("title")
    private String title;

    /** 档案年度 */
    @TableField("archive_year")
    private Integer archiveYear;

    /** 保管年限 */
    @TableField("retention_years")
    private Integer retentionYears;

    /** 载体:PAPER/ELECTRONIC */
    @TableField("carrier_type")
    private String carrierType;

    /** 文件清单JSON */
    @TableField("file_manifest")
    private String fileManifest;

    /** 政策判定结果 */
    @TableField("policy_mode")
    private String policyMode;

    /** 政策判定时间(LocalDateTime) */
    @TableField("policy_checked_at")
    private LocalDateTime policyCheckedAt;

    /** RECEIVED/CHECKED/CONVERTED/RETURNED/REJECTED */
    @TableField("status")
    private String status;

    /** 回写的生命周期阶段 */
    @TableField("lifecycle_stage")
    private String lifecycleStage;

    /** 转换生成的档案卷ID */
    @TableField("archive_id")
    private Long archiveId;

    /** FM3-1退回原因 */
    @TableField("return_reason")
    private String returnReason;

    /** 退回时间(LocalDateTime) */
    @TableField("returned_at")
    private LocalDateTime returnedAt;

    /** 退回操作人 */
    @TableField("returned_by")
    private Long returnedBy;

    /** 提交人 */
    @TableField("submitter_id")
    private Long submitterId;

    /** 提交时间(LocalDateTime) */
    @TableField("submitted_at")
    private LocalDateTime submittedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;

    @TableField(exist = false)
    private String archiveNo;

    @TableField(exist = false)
    private String archiveTitle;
}
