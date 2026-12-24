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
 * 外部系统推送通道（密钥只存hash）.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_inbound_channel")
public class ArInboundChannel implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 通道编码 */
    @TableField("channel_code")
    private String channelCode;

    /** 通道名称 */
    @TableField("channel_name")
    private String channelName;

    /** 密钥SHA-256 */
    @TableField("secret_hash")
    private String secretHash;

    /** 允许的source_type逗号串 */
    @TableField("allowed_source_types")
    private String allowedSourceTypes;

    /** 是否启用 */
    @TableField("enabled")
    private Integer enabled;

    /** 验签时间窗秒 */
    @TableField("max_skew_seconds")
    private Integer maxSkewSeconds;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
