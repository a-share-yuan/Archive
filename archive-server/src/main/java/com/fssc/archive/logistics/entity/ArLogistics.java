package com.fssc.archive.logistics.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 实物档案物流单（借阅邮寄 / 移交 / 销毁出库等实物移转的运单与轨迹）。
 *
 * <p>状态机：{@code CREATED → PICKED → IN_TRANSIT → SIGNED}；
 * 异常分支：{@code PICKED/IN_TRANSIT → REJECTED → RETURNED}，或 {@code IN_TRANSIT → RETURNED}。
 * 终态 {@code SIGNED/RETURNED} 不再变更。</p>
 */
@Data
@TableName("ar_logistics")
public class ArLogistics implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段】 */
    @TableField("tenant_id")
    private Long tenantId;

    /** 物流单号 WL-yyyyMMdd-001 */
    @TableField("logistics_no")
    private String logisticsNo;

    /** 业务类型：BORROW 借阅邮寄 / HANDOVER 移交 / DESTROY 销毁出库 */
    @TableField("biz_type")
    private String bizType;

    /** 关联业务单据 ID（可空） */
    @TableField("biz_id")
    private Long bizId;

    /** 关联案卷 ID */
    @TableField("archive_id")
    private Long archiveId;

    /** 关联案卷号快照 */
    @TableField("archive_no")
    private String archiveNo;

    /** 承运商：SF / EMS / ZTO / YTO / OTHER */
    @TableField("carrier")
    private String carrier;

    /** 快递运单号（登记时可为空，揽收前补齐） */
    @TableField("waybill_no")
    private String waybillNo;

    /** 寄件人 / 移交方 */
    @TableField("sender")
    private String sender;

    /** 收件人 / 接收方 */
    @TableField("receiver")
    private String receiver;

    /** 寄出地点 */
    @TableField("from_location")
    private String fromLocation;

    /** 收件地点 */
    @TableField("to_location")
    private String toLocation;

    /** 状态：CREATED/PICKED/IN_TRANSIT/SIGNED/REJECTED/RETURNED */
    @TableField("status")
    private String status;

    /** 签收人 */
    @TableField("signer")
    private String signer;

    /** 签收时间 */
    @TableField("signed_at")
    private LocalDateTime signedAt;

    /** 轨迹事件 JSON 数组（append-only 文本快照） */
    @TableField("trace_json")
    private String traceJson;

    /** 备注 */
    @TableField("remark")
    private String remark;

    @TableField("created_by")
    private Long createdBy;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
