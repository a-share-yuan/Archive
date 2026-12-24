package com.fssc.archive.auth.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 菜单（照搬 BCP sys_menu）。 */
@Data
@TableName("sys_menu")
public class SysMenu implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("menu_code")
    private String menuCode;
    @TableField("menu_name")
    private String menuName;
    @TableField("parent_code")
    private String parentCode;
    @TableField("path")
    private String path;
    @TableField("icon")
    private String icon;
    @TableField("sort_no")
    private Integer sortNo;
    @TableField("visible")
    private Integer visible;
    @TableField("create_time")
    private LocalDateTime createTime;
}
