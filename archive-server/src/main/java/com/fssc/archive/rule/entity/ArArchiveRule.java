package com.fssc.archive.rule.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 归档规则。
 *
 * <p>通过配置项维护归档标准：
 * <ul>
 *   <li>{@code bizType} 业务类型（BILL/VOUCHER/CONTRACT/…）</li>
 *   <li>{@code retentionYears} 保管年限（会计档案管理办法：原始凭证/账簿 30 年、月/季 10 年）</li>
 *   <li>{@code groupRule} 组卷规则（PER_YEAR 按年 / PER_MONTH 按月 / PER_COMPANY 按公司）</li>
 *   <li>{@code numberingRule} 编号规则模板</li>
 * </ul>
 */
@Data
@TableName("ar_archive_rule")
public class ArArchiveRule implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段】 */
    @TableField("tenant_id")
    private Long tenantId;

    /** 业务类型 */
    @TableField("biz_type")
    private String bizType;

    /** 规则名称 */
    @TableField("rule_name")
    private String ruleName;

    /** 保管年限 */
    @TableField("retention_years")
    private Integer retentionYears;

    /** 组卷规则：PER_YEAR 按年 / PER_MONTH 按月 / PER_COMPANY 按公司 */
    @TableField("group_rule")
    private String groupRule;

    /** 编号规则模板（占位符 {YEAR}{MONTH}{SEQ}） */
    @TableField("numbering_rule")
    private String numberingRule;

    /** 是否启用 */
    @TableField("enabled")
    private Boolean enabled;

    /** 生效起（YYYY-MM-DD） */
    @TableField(value = "effective_from", updateStrategy = FieldStrategy.ALWAYS)
    private String effectiveFrom;

    /** 生效止（YYYY-MM-DD，空＝长期） */
    @TableField(value = "effective_to", updateStrategy = FieldStrategy.ALWAYS)
    private String effectiveTo;

    @TableField("remark")
    private String remark;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;

    @TableField("del_flag")
    private Integer delFlag;
}
