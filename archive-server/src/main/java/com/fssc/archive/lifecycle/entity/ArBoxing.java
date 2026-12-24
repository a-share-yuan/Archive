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
 * 档案装箱入柜动作台账.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_boxing")
public class ArBoxing implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 档案卷ID */
    @TableField("archive_id")
    private Long archiveId;

    /** 档案盒ID */
    @TableField("box_id")
    private Long boxId;

    /** BIND/UNBIND/SEAL/SHELF */
    @TableField("action")
    private String action;

    /** 货架号 */
    @TableField("shelf_code")
    private String shelfCode;

    /** 原盒ID */
    @TableField("from_box_id")
    private Long fromBoxId;

    /** 经办人 */
    @TableField("operator_id")
    private Long operatorId;

    /** 动作时间(LocalDateTime) */
    @TableField("acted_at")
    private LocalDateTime actedAt;

    /** 备注 */
    @TableField("remark")
    private String remark;

    @TableField(exist = false)
    private String boxNo;

    @TableField(exist = false)
    private String fromBoxNo;

    @TableField(exist = false)
    private String operatorName;
}
