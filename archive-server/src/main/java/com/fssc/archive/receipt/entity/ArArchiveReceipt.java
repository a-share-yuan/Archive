package com.fssc.archive.receipt.entity;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 档案接收移交清单。 */
@Data
@TableName("ar_archive_receipt")
public class ArArchiveReceipt implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String receiptNo;

    private String fromParty;

    private String toParty;

    private LocalDate receiptDate;

    /** DRAFT / CONFIRMED */
    private String status;

    private Integer itemCount;

    private Integer volumeCount;

    private String remark;

    private Long createdBy;

    private LocalDateTime createdAt;

    private Long confirmedBy;

    private LocalDateTime confirmedAt;

    @TableField(exist = false)
    private String createdByName;

    @TableField(exist = false)
    private String confirmedByName;
}
