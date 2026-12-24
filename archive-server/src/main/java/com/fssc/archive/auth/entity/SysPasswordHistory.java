package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/** 口令历史（照搬 BCP sys_password_history）。 */
@Data
@TableName("sys_password_history")
public class SysPasswordHistory implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("username") private String username;
    @TableField("password_hash") private String passwordHash;
    @TableField("create_time") private LocalDateTime createTime;
}
