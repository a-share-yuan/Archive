package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/** 登录日志（SOX C4/C6）。 */
@Data
@TableName("sys_login_log")
public class SysLoginLog implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final String RESULT_SUCCESS = "SUCCESS";
    public static final String RESULT_FAILURE = "FAILURE";
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("username") private String username;
    @TableField("ip") private String ip;
    @TableField("result") private String result;
    @TableField("message") private String message;
    @TableField("create_time") private LocalDateTime createTime;
}
