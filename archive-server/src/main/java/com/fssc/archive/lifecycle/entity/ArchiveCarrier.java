package com.fssc.archive.lifecycle.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;

/**
 * 案卷载体件（op_archive_carrier）。
 *
 * <p><b>分层约束</b>：库位属于纸质载体件，不属于案卷本身。
 * 一卷可有：电子原件、纸质原件、纸质打印副本、数字化副本；
 * {@code op_archive.carrier_type} 只表示原件载体，
 * {@code op_archive.box_id} 只镜像 PAPER / ORIGINAL 的盒位，供既有取件链路复用。</p>
 *
 * <p>唯一键 {@code (tenant_id, archive_id, carrier_type, carrier_role)}：
 * 每种角色只保留一行；撤销用 {@code status=WITHDRAWN} 表达，不做软删。</p>
 */
@Data
@TableName("op_archive_carrier")
public class ArchiveCarrier implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String ELECTRONIC = "ELECTRONIC";
    public static final String PAPER = "PAPER";
    public static final String ORIGINAL = "ORIGINAL";
    public static final String PRINT_COPY = "PRINT_COPY";
    public static final String DIGITIZED_COPY = "DIGITIZED_COPY";
    public static final String ACTIVE = "ACTIVE";
    public static final String PENDING_CONFIRM = "PENDING_CONFIRM";
    public static final String WITHDRAWN = "WITHDRAWN";
    public static final String DISPOSED = "DISPOSED";

    @TableId(type = IdType.AUTO)
    private Long id;

    @JsonIgnore
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 所属案卷 op_archive.id */
    private Long archiveId;

    /** ELECTRONIC / PAPER */
    private String carrierType;

    /** ORIGINAL / PRINT_COPY / DIGITIZED_COPY */
    private String carrierRole;

    /** 档案盒ID，仅 PAPER 使用 */
    private Long boxId;

    /** 电子载体：存储系统 */
    private String storageSystem;

    /** 电子载体：存储路径/对象前缀 */
    private String storagePath;

    /** 电子载体：备份介质编号 */
    private String backupMediaNo;

    /** 电子载体：备份周期 */
    private String backupCycle;

    /** 副本指向的原件载体件ID */
    private Long linkedCarrierId;

    /** ACTIVE / PENDING_CONFIRM / WITHDRAWN / DISPOSED（随卷销毁） */
    private String status;

    private String remark;

    private Long createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    // ===== 读侧补充（零 DDL）：由 ArchiveCarrierService 按盒批量回填 =====

    @TableField(exist = false)
    private String boxNo;

    @TableField(exist = false)
    private Long shelfId;

    @TableField(exist = false)
    private String shelfCode;

    @TableField(exist = false)
    private String areaName;

    @TableField(exist = false)
    private Integer rowNo;

    @TableField(exist = false)
    private Integer colNo;

    @TableField(exist = false)
    private Integer layerNo;
}
