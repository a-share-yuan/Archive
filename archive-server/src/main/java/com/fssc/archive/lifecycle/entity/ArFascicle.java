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
 * 档案分册（档案分册+发票分册统一）.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_fascicle")
public class ArFascicle implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 所属档案卷 */
    @TableField("archive_id")
    private Long archiveId;

    /** 分册号 */
    @TableField("fascicle_no")
    private String fascicleNo;

    /** ARCHIVE/INVOICE */
    @TableField("fascicle_type")
    private String fascicleType;

    /** 册序号 */
    @TableField("seq_no")
    private Integer seqNo;

    /** 册内件数 */
    @TableField("item_count")
    private Integer itemCount;

    /** 起页 */
    @TableField("page_from")
    private Integer pageFrom;

    /** 止页 */
    @TableField("page_to")
    private Integer pageTo;

    /** 总页数 */
    @TableField("total_pages")
    private Integer totalPages;

    /** 封面打印时间(LocalDateTime) */
    @TableField("cover_printed_at")
    private LocalDateTime coverPrintedAt;

    /** 清单打印时间(LocalDateTime) */
    @TableField("list_printed_at")
    private LocalDateTime listPrintedAt;

    /** 是否已装订封册 */
    @TableField("sealed")
    private Integer sealed;

    /** 备注 */
    @TableField("remark")
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
