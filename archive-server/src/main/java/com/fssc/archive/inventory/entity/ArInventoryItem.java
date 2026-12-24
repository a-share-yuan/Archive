package com.fssc.archive.inventory.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 档案盘点明细。 */
@Data
@TableName("ar_inventory_item")
public class ArInventoryItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long taskId;

    private Long archiveId;

    private String archiveNo;

    private String title;

    private Long expectedBoxId;

    private String expectedBoxNo;

    private String expectedShelfCode;

    private String actualShelfCode;

    /** PRESENT / MISPLACED / MISSING / EXTRA */
    private String result;

    private LocalDateTime scannedAt;

    private Long operatorId;

    private String remark;

    @TableField(exist = false)
    private String operatorName;
}
