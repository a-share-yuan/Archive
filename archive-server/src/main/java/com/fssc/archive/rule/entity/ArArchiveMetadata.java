package com.fssc.archive.rule.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("ar_archive_metadata")
public class ArArchiveMetadata implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("tenant_id")
    private Long tenantId;
    @TableField("archive_id")
    private Long archiveId;
    @TableField("template_id")
    private Long templateId;
    @TableField("field_code")
    private String fieldCode;
    @TableField("field_name")
    private String fieldName;
    @TableField("field_type")
    private String fieldType;
    @TableField("required")
    private Boolean required;
    @TableField("field_value")
    private String fieldValue;
    @TableField("sort_no")
    private Integer sortNo;
    @TableField("create_time")
    private LocalDateTime createTime;
    @TableField("update_time")
    private LocalDateTime updateTime;
    @TableLogic
    @TableField("del_flag")
    private Integer delFlag;
}
