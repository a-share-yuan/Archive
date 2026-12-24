package com.fssc.archive.preservation.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 完整性巡检任务。 */
@Data
@TableName("ar_integrity_inspection")
public class ArIntegrityInspection implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String taskNo;

    private String status;

    private Integer totalCount;

    private Integer matchedCount;

    private Integer mismatchedCount;

    private Long startedBy;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    @TableField(exist = false)
    private String startedByName;
}
