package com.fssc.archive.inventory.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 档案盘点任务。 */
@Data
@TableName("ar_inventory_task")
public class ArInventoryTask implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String taskNo;

    /** SHELF / BOX */
    private String scopeType;

    private Long scopeId;

    private String scopeName;

    /** RUNNING / DONE / CANCELLED */
    private String status;

    private Integer expectedCount;

    private Integer scannedCount;

    private Integer presentCount;

    private Integer misplacedCount;

    private Integer missingCount;

    private Integer extraCount;

    private Long startedBy;

    private LocalDateTime startedAt;

    private LocalDateTime finishedAt;

    private String remark;

    @TableField(exist = false)
    private String startedByName;
}
