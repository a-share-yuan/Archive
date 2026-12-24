package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/** 用户-角色授权（照搬 BCP sys_user_role）。 */
@Data
@TableName("sys_user_role")
public class SysUserRole implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("username") private String username;
    @TableField("role_code") private String roleCode;
    @TableField("create_time") private LocalDateTime createTime;
}
