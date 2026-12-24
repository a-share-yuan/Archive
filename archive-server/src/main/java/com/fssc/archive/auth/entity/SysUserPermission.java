package com.fssc.archive.auth.entity;

import java.io.Serializable;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/** 用户直授/禁用权限（DENY 恒优先）。 */
@Data
@TableName("sys_user_permission")
public class SysUserPermission implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("username") private String username;
    @TableField("perm_code") private String permCode;
    @TableField("grant_type") private String grantType;
}
