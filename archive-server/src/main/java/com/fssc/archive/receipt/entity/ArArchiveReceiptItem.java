package com.fssc.archive.receipt.entity;

import java.io.Serializable;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** 档案接收清单明细。 */
@Data
@TableName("ar_archive_receipt_item")
public class ArArchiveReceiptItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long receiptId;

    private Integer seqNo;

    private Long archiveId;

    private String archiveNo;

    private String title;

    private String archiveType;

    private Integer archiveYear;

    private Integer volumeCount;

    private Integer pageCount;

    private String boxNo;

    private String shelfCode;

    private String remark;
}
