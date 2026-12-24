package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 系统角色（照搬 BCP sys_role）。 */
@Data
@TableName("sys_role")
public class SysRole implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("role_code")
    private String roleCode;
    @TableField("role_name")
    private String roleName;
    @TableField("description")
    private String description;
    @TableField("status")
    private String status;
    @TableField("builtin")
    private Integer builtin;
    @TableField("role_type")
    private String roleType;
    @TableField("parent_role_code")
    private String parentRoleCode;
    @TableField("org_scope")
    private String orgScope;
    @TableField("create_time")
    private LocalDateTime createTime;
    @TableField("update_time")
    private LocalDateTime updateTime;
}
