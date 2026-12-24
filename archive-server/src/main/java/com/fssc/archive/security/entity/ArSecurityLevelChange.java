package com.fssc.archive.security.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 档案密级变更记录（只增不改，支撑定密审计）。 */
@Data
@TableName("ar_security_level_change")
public class ArSecurityLevelChange implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long archiveId;

    private String fromLevel;

    private String toLevel;

    private String reason;

    private Long operatorId;

    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String operatorName;

    @TableField(exist = false)
    private String archiveNo;
}
