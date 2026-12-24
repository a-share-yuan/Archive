package com.fssc.archive.fournature.entity;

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
 * 档案四性检测记录（真实性 / 完整性 / 可用性 / 安全性）。
 *
 * <p>对应 GB/T 39784《电子档案管理系统通用功能要求》的四性检测项。
 * 每一次检测独立留痕，四维各自记录结论与判定依据，报告落盘可下载，
 * 供归档门禁与等级保护测评举证使用。</p>
 */
@Data
@TableName("ar_four_nature_check")
public class ArFourNatureCheck implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 结论取值：通过 */
    public static final String PASS = "PASS";
    /** 结论取值：通过但有风险提示（不阻断归档，需留痕） */
    public static final String WARN = "WARN";
    /** 结论取值：不通过（阻断归档） */
    public static final String FAIL = "FAIL";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    @TableField("archive_id")
    private Long archiveId;

    @TableField("archive_no")
    private String archiveNo;

    @TableField("check_no")
    private String checkNo;

    @TableField("check_time")
    private LocalDateTime checkTime;

    @TableField("operator")
    private String operator;

    @TableField("authenticity_status")
    private String authenticityStatus;

    @TableField("authenticity_detail")
    private String authenticityDetail;

    @TableField("integrity_status")
    private String integrityStatus;

    @TableField("integrity_detail")
    private String integrityDetail;

    @TableField("usability_status")
    private String usabilityStatus;

    @TableField("usability_detail")
    private String usabilityDetail;

    @TableField("security_status")
    private String securityStatus;

    @TableField("security_detail")
    private String securityDetail;

    @TableField("overall_status")
    private String overallStatus;

    /** 百分制得分（四维各 25 分） */
    @TableField("score")
    private Integer score;

    @TableField("report_path")
    private String reportPath;

    /** 触发来源：MANUAL 手工检测 / ARCHIVE_GATE 归档门禁 */
    @TableField("trigger_source")
    private String triggerSource;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField("del_flag")
    private Integer delFlag;
}
