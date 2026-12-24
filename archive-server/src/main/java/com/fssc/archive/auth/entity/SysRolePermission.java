package com.fssc.archive.auth.entity;

import java.io.Serializable;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/** 角色-权限授权。 */
@Data
@TableName("sys_role_permission")
public class SysRolePermission implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("role_code") private String roleCode;
    @TableField("perm_code") private String permCode;
}
