package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;

/** 系统用户（照搬 BCP bcp_portal_user，去 portal/partner 耦合）。 */
@Data
@TableName("sys_user")
public class SysUser implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("username")
    private String username;
    @TableField("password_hash")
    @JsonIgnore
    private String passwordHash;
    @TableField("real_name")
    private String realName;
    @TableField("status")
    private String status;
    /** 用户密级：PUBLIC / INTERNAL / CONFIDENTIAL / SECRET，决定可读档案的最高密级 */
    @TableField("security_level")
    private String securityLevel;
    @TableField("tenant_id")
    private Long tenantId;
    @TableField("data_scope")
    private Integer dataScope;
    @TableField("company_id")
    private Long companyId;
    @TableField("dept_id")
    private Long deptId;
    @TableField("pwd_updated_time")
    private LocalDateTime pwdUpdatedTime;
    @TableField("fail_count")
    private Integer failCount;
    @TableField("locked_until")
    private LocalDateTime lockedUntil;
    @TableField("last_login_time")
    private LocalDateTime lastLoginTime;
    @TableField("create_time")
    private LocalDateTime createTime;
    @TableField("update_time")
    private LocalDateTime updateTime;
    @TableField("del_flag")
    private Integer delFlag;

    /** 以下为登录响应下发的派生字段（非表字段）。 */
    @TableField(exist = false)
    private java.util.List<String> roles;
    @TableField(exist = false)
    private java.util.List<String> menus;
    @TableField(exist = false)
    private java.util.List<String> perms;
    @TableField(exist = false)
    private java.util.Map<String, Object> pwdSecurity;
}
