package com.fssc.archive.auth.entity;

import java.io.Serializable;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/** 安全策略配置（照搬 BCP sys_security_config）。 */
@Data
@TableName("sys_security_config")
public class SysSecurityConfig implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("config_key") private String configKey;
    @TableField("config_value") private String configValue;
    @TableField("description") private String description;
}
