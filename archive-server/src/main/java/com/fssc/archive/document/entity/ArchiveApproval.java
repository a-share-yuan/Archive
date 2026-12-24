package com.fssc.archive.document.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 归档审批单（ar_archive_approval）。
 *
 * <p>「执行归档」只把卷推进到 {@code ARCHIVING}，定稿结论由本表的审批单承载：
 * 本机审批（source=LOCAL）与外部会计系统 FM_ARCHIVE 流程回调（source=FSSC）
 * 写同一个结论落点，两条链路不会各自维护一套「批没批」的事实。</p>
 *
 * <p>一轮审批一行：驳回后卷退回待归档，重新执行归档时轮次加 1，历史轮次保留可查。</p>
 */
@Data
@TableName("ar_archive_approval")
public class ArchiveApproval implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 案卷ID（op_archive.id） */
    private Long archiveId;

    /** 审批轮次：同一卷每次执行归档加 1 */
    private Integer roundNo;

    /** PENDING待审批 / APPROVED通过 / REJECTED驳回 */
    private String status;

    /** 归档发起人（立卷人）userId：职责分离判据，本人不得审批本人发起 */
    private Long applicantId;

    /** 审批人 userId */
    private Long approverId;

    /** 审批人姓名快照 */
    private String approverName;

    /** 审批结论时间 */
    private LocalDateTime decidedAt;

    /** 审批意见（驳回必填，不少于 5 字） */
    private String remark;

    /** 结论来源：LOCAL 本机审批 / FSSC 会计系统流程回调（列名 source_type，避用各库保留字 source） */
    @TableField("source_type")
    private String source;

    /** 会计系统 FM_ARCHIVE 流程实例号（本机模式为空） */
    private String procInstId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    // ───── 读侧补充（非表列） ─────

    /** 案卷编号 */
    @TableField(exist = false)
    private String archiveNo;

    /** 案卷题名 */
    @TableField(exist = false)
    private String archiveTitle;

    /** 档案类型（BILL/EXPENSE/...） */
    @TableField(exist = false)
    private String archiveType;

    /** 载体类型：PAPER/ELECTRONIC */
    @TableField(exist = false)
    private String carrierType;

    /** 立卷人姓名 */
    @TableField(exist = false)
    private String applicantName;

    /** 当前登录人是否可对这张单签署（前端按钮门控，服务端仍逐次校验） */
    @TableField(exist = false)
    private Boolean canDecide;

    /** 不可签署的原因（来源模式/身份/案卷状态），前端原样提示，避免前端各猜一套措辞 */
    @TableField(exist = false)
    private String decideBlockedReason;
}
