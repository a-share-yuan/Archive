package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 权限点（照搬 BCP sys_permission）。 */
@Data
@TableName("sys_permission")
public class SysPermission implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("perm_code")
    private String permCode;
    @TableField("perm_name")
    private String permName;
    @TableField("perm_type")
    private String permType;
    @TableField("parent_code")
    private String parentCode;
    @TableField("url_pattern")
    private String urlPattern;
    @TableField("http_method")
    private String httpMethod;
    @TableField("field_owner")
    private String fieldOwner;
    @TableField("sort_no")
    private Integer sortNo;
    @TableField("builtin")
    private Integer builtin;
    @TableField("description")
    private String description;
    @TableField("create_time")
    private LocalDateTime createTime;
}
