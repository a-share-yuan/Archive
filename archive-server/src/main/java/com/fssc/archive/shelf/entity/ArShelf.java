package com.fssc.archive.shelf.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 库位 / 货架实体。
 *
 * <p>记录实体件库位；审计查看纸质原件时由系统返回货架号，档案员据此取件。电子件不需要库位。</p>
 */
@Data
@TableName("ar_shelf")
public class ArShelf implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段】 */
    @TableField("tenant_id")
    private Long tenantId;

    /** 库位编号（货架号），租户内唯一，如 A-03-02-15 */
    @TableField("shelf_code")
    private String shelfCode;

    /** 库房/区域名称 */
    @TableField("area_name")
    private String areaName;

    /** 排 */
    @TableField("row_no")
    private Integer rowNo;

    /** 列 */
    @TableField("col_no")
    private Integer colNo;

    /** 层 */
    @TableField("layer_no")
    private Integer layerNo;

    /** 容量（可放档案盒数） */
    @TableField("capacity")
    private Integer capacity;

    /** 已占用盒数 */
    @TableField("used_count")
    private Integer usedCount;

    /** 状态：NORMAL 正常 / DISABLED 停用 */
    @TableField("status")
    private String status;

    /** 备注 */
    @TableField("remark")
    private String remark;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;

    @TableField("del_flag")
    private Integer delFlag;
}
