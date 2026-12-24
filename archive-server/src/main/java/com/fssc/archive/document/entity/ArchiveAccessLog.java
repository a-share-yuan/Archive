package com.fssc.archive.document.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 档案访问日志（archive_access_log）。记录档案的访问/下载/打印行为。 */
@Data
@TableName("archive_access_log")
public class ArchiveAccessLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 调阅申请单号（JY+yyyyMMdd+流水）：wf_instance/wf_task 的 biz_no 取此列，待办与全链路追溯按它检索 */
    private String accessNo;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 档案ID */
    private Long archiveId;

    /** 访问类型：以 {@code ArchiveAccessService.ACCESS_TYPES}（READ/COPY/VIEW）为准，列注释里的 DOWNLOAD/PRINT 无写入位置 */
    private String accessType;

    /** 访问原因 */
    private String accessReason;

    /** 申请人ID */
    private Long requesterId;

    /** 审批人ID */
    private Long approverId;

    /** 审批状态：PENDING/APPROVED/REJECTED */
    private String approvalStatus;

    /** 审批意见：驳回时必填，写入时间线供申请人核对理由 */
    private String approvalRemark;

    /** 审批通过时间 */
    private LocalDateTime approvedAt;

    /** 实际访问时间 */
    private LocalDateTime accessedAt;

    /**
     * 授予访问时间（独立闸门）：审批通过不等于可读，档案岗【授予访问】后写此列，
     * 取阅端点以它为准；为空的已批准单仍不可查看档案内容。
     */
    private LocalDateTime grantedAt;

    /** 授予人ID */
    private Long grantedBy;

    /** IP地址 */
    private String ipAddress;

    /** 查阅介质（V1.1.0）：ELECTRONIC电子 / PHYSICAL实物 */
    private String accessMedium;

    /** 实物交接单ID（V1.1.0，指向 ar_handover.id） */
    private Long handoverId;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 申请人姓名（sys_user.nick_name，缺失回退登录号），由 requester_id 反查（非表列）。
     * 调阅列表「申请人」列不能只拿裸 ID，前端本地 join 出来的是工号。
     */
    @TableField(exist = false)
    private String requesterName;

    /** 申请人登录号/工号（sys_user.user_name，非表列）：与姓名并存，不互相替换 */
    @TableField(exist = false)
    private String requesterUserName;

    @TableField(exist = false)
    private String approverName;

    @TableField(exist = false)
    private String archiveNo;

    @TableField(exist = false)
    private String archiveTitle;
}