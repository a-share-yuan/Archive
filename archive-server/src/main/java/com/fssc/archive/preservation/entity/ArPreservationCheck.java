package com.fssc.archive.preservation.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 长期保存逐卷检查项。 */
@Data
@TableName("ar_preservation_check")
public class ArPreservationCheck implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long taskId;

    private Long archiveId;

    private String archiveNo;

    private String title;

    /** PASS / FAIL */
    private String result;

    private String dimensionsJson;

    private String failReason;

    private LocalDateTime checkedAt;
}
