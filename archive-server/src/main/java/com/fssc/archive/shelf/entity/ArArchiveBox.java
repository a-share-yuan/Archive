package com.fssc.archive.shelf.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 档案盒实体。
 *
 * <p>一盒装多卷；卷与盒的绑定关系决定了取件路径：凭证 → 档案卷 → 档案盒 → 库位货架号。
 */
@Data
@TableName("ar_archive_box")
public class ArArchiveBox implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段】 */
    @TableField("tenant_id")
    private Long tenantId;

    /** 盒号，租户内唯一 */
    @TableField("box_no")
    private String boxNo;

    /** 所属档案年度 */
    @TableField("archive_year")
    private Integer archiveYear;

    /** 档案类型 */
    @TableField("archive_type")
    private String archiveType;

    /** 归档方案编号 */
    @TableField("scheme_no")
    private String schemeNo;

    /** 所属库位 ID（指向 ar_shelf.id） */
    @TableField("shelf_id")
    private Long shelfId;

    /** 冗余的货架号（便于直显，免联表） */
    @TableField("shelf_code")
    private String shelfCode;

    /** 卷数 */
    @TableField("volume_count")
    private Integer volumeCount;

    /** 状态：SEALED 已封盒 / OPEN 在用 / DESTROYED 已销毁 */
    @TableField("status")
    private String status;

    /** 封盒时间 */
    @TableField("sealed_at")
    private LocalDateTime sealedAt;

    @TableField("remark")
    private String remark;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;

    @TableField("del_flag")
    private Integer delFlag;
}
