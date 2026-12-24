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
 * 销毁监销回执.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_destroy_supervision")
public class ArDestroySupervision implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 销毁审批单ID */
    @TableField("destroy_id")
    private Long destroyId;

    /** 监销人ID列表JSON */
    @TableField("supervisor_ids")
    private String supervisorIds;

    /** 监销意见 */
    @TableField("supervision_opinion")
    private String supervisionOpinion;

    /** SHRED/PULP/ERASE */
    @TableField("destroy_method")
    private String destroyMethod;

    /** 销毁地点 */
    @TableField("destroy_location")
    private String destroyLocation;

    /** 应销毁件数 */
    @TableField("planned_count")
    private Integer plannedCount;

    /** 实销件数 */
    @TableField("actual_count")
    private Integer actualCount;

    /** 销毁回执号 */
    @TableField("receipt_no")
    private String receiptNo;

    /** 回执文件ID */
    @TableField("receipt_file_id")
    private Long receiptFileId;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;

    @TableField(exist = false)
    private String supervisorNames;
    @TableField(exist = false)
    private String receiptFileName;
}
