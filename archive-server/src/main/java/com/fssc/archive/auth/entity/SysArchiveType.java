package com.fssc.archive.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("sys_archive_type")
public class SysArchiveType implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("type_code")
    private String typeCode;
    @TableField("label")
    private String label;
    @TableField("sort_order")
    private Integer sortOrder;
    @TableField("enabled")
    private Integer enabled;
    @TableField("builtin")
    private Integer builtin;
    @TableField("tenant_id")
    private Long tenantId;
    @TableField("create_time")
    private LocalDateTime createTime;
    @TableField("update_time")
    private LocalDateTime updateTime;
}