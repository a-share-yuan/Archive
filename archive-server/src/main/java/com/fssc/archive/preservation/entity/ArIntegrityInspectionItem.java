package com.fssc.archive.preservation.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 完整性巡检明细。 */
@Data
@TableName("ar_integrity_inspection_item")
public class ArIntegrityInspectionItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long inspectionId;

    private Long archiveId;

    private String archiveNo;

    private String title;

    /** MATCH / MISMATCH / SKIP */
    private String result;

    private String storedHash;

    private String actualHash;

    private String detail;

    private LocalDateTime checkedAt;
}
