package com.fssc.archive.lifecycle.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 实物交接台账（借阅/归还/转移统一）.
 *
 * <p>由 sql/V1.0.0_archive_full.sql 的 V1.1.0_lifecycle 段建立，字段与 DDL 逐字对齐。
 * 生命周期融合设计见 docs/归档生命周期融合设计.md。
 */
@Data
@TableName("ar_handover")
public class ArHandover implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 交接单号 */
    @TableField("handover_no")
    private String handoverNo;

    /** 档案卷ID */
    @TableField("archive_id")
    private Long archiveId;

    /** 关联调阅申请 */
    @TableField("access_log_id")
    private Long accessLogId;

    /** BORROW/RETURN/TRANSFER */
    @TableField("action")
    private String action;

    /** 涉及档案盒 */
    @TableField("box_id")
    private Long boxId;

    /** 交接时货架号快照 */
    @TableField("shelf_code")
    private String shelfCode;

    /** 交出方 */
    @TableField("from_party")
    private String fromParty;

    /** 接收方 */
    @TableField("to_party")
    private String toParty;

    /** 保管人 */
    @TableField("custodian_id")
    private Long custodianId;

    /** 交接件清单JSON */
    @TableField("item_list")
    private String itemList;

    /** 应还时间(LocalDateTime) */
    @TableField("due_at")
    private LocalDateTime dueAt;

    /** 实际交接时间(LocalDateTime) */
    @TableField("actual_at")
    private LocalDateTime actualAt;

    /** INTACT/DAMAGED/MISSING */
    @TableField("condition_check")
    private String conditionCheck;

    /** 交接回执文件ID */
    @TableField("receipt_file_id")
    private Long receiptFileId;

    /** PENDING/APPROVED/COMPLETED/OVERDUE/CANCELLED */
    @TableField("status")
    private String status;

    /** 经办人 */
    @TableField("operator_id")
    private Long operatorId;

    /** 备注 */
    @TableField("remark")
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;

    @TableField(exist = false)
    private String custodianName;
    @TableField(exist = false)
    private String operatorName;
    @TableField(exist = false)
    private String archiveNo;
    @TableField(exist = false)
    private String archiveTitle;
    @TableField(exist = false)
    private String boxNo;
}
