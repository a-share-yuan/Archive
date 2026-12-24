package com.fssc.archive.preservation.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 长期保存执行任务。 */
@Data
@TableName("ar_preservation_task")
public class ArPreservationTask implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String taskNo;

    private Integer scopeYear;

    /** RUNNING / DONE / CANCELLED */
    private String status;

    private Integer totalCount;

    private Integer passedCount;

    private Integer failedCount;

    private Long startedBy;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private String remark;

    @TableField(exist = false)
    private String startedByName;
}
