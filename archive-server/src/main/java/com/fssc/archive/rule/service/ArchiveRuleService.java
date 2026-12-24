package com.fssc.archive.rule.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.rule.entity.ArArchiveRule;
import com.fssc.archive.rule.mapper.ArArchiveRuleMapper;

import lombok.RequiredArgsConstructor;

/**
 * 归档规则引擎。
 *
 * <p>归档标准通过规则配置，无需修改代码或重新发版。
 *
 * <p>规则优先级：业务类型精确匹配 → 通用默认。命中后给出保管年限与组卷口径，
 * 供立卷时写入 {@code op_archive.retention_years} / {@code scheme_no}。
 */
@Service
@RequiredArgsConstructor
public class ArchiveRuleService {

    private final ArArchiveRuleMapper ruleMapper;

    /**
     * 取某业务类型生效的规则。
     *
     * @param bizType 业务类型（BILL/VOUCHER/CONTRACT/…）
     * @return 规则；无配置返回 null（调用方落默认值）
     */
    public ArArchiveRule resolve(String bizType) {
        List<ArArchiveRule> rules = activeRules(bizType == null ? "BILL" : bizType);
        if (!rules.isEmpty()) {
            return rules.get(0);
        }
        List<ArArchiveRule> all = activeRules("ALL");
        return all.isEmpty() ? null : all.get(0);
    }

    private List<ArArchiveRule> activeRules(String bizType) {
        String today = LocalDate.now().toString();
        return ruleMapper.selectList(new LambdaQueryWrapper<ArArchiveRule>()
                .eq(ArArchiveRule::getBizType, bizType)
                .eq(ArArchiveRule::getEnabled, Boolean.TRUE)
                .and(query -> query.isNull(ArArchiveRule::getEffectiveFrom)
                        .or().eq(ArArchiveRule::getEffectiveFrom, "")
                        .or().le(ArArchiveRule::getEffectiveFrom, today))
                .and(query -> query.isNull(ArArchiveRule::getEffectiveTo)
                        .or().eq(ArArchiveRule::getEffectiveTo, "")
                        .or().ge(ArArchiveRule::getEffectiveTo, today))
                .orderByDesc(ArArchiveRule::getId));
    }

    /**
     * 取保管年限（规则未配置时按会计档案管理办法默认值兜底）。
     *
     * <p>《会计档案管理办法》（财政部 国家档案局令第79号）保管期限表：
     * 原始凭证、账簿 30 年；月度/季度财务会计报告 10 年。
     *
     * @param bizType 业务类型
     * @return 保管年限
     */
    public int retentionYearsOf(String bizType) {
        ArArchiveRule rule = resolve(bizType);
        if (rule != null && rule.getRetentionYears() != null && rule.getRetentionYears() > 0) {
            return rule.getRetentionYears();
        }
        return switch (bizType == null ? "" : bizType) {
            // 会计账簿（总账/明细账/日记账）与原始凭证同为 30 年（79 号令第十四条口径）
            case "BILL", "VOUCHER", "EXPENSE", "CONTRACT", "LEDGER" -> 30;
            case "REPORT" -> 10;
            default -> 10;
        };
    }

    /**
     * 取归档方案编号（规则未配置时用默认方案号）。
     *
     * @param bizType 业务类型
     * @return 方案编号
     */
    public String schemeNoOf(String bizType) {
        ArArchiveRule rule = resolve(bizType);
        if (rule != null && rule.getNumberingRule() != null && !rule.getNumberingRule().isBlank()) {
            return rule.getNumberingRule();
        }
        return "SCHEME-" + (bizType == null ? "DEFAULT" : bizType);
    }

    /**
     * 新增规则。
     *
     * @param rule 规则
     * @return 新规则 ID
     */
    @Transactional
    public Long create(ArArchiveRule rule) {
        normalize(rule);
        rule.setTenantId(TenantContext.getTenantId());
        ruleMapper.insert(rule);
        return rule.getId();
    }

    /**
     * 更新规则。
     *
     * @param rule 规则
     */
    @Transactional
    public void update(ArArchiveRule rule) {
        if (rule.getId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "规则 ID 不能为空");
        }
        normalize(rule);
        rule.setTenantId(null);
        ruleMapper.updateById(rule);
    }

    private void normalize(ArArchiveRule rule) {
        if (rule.getEnabled() == null) {
            rule.setEnabled(Boolean.TRUE);
        }
        if (rule.getRetentionYears() == null || rule.getRetentionYears() <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "保管年限必须大于 0");
        }
        rule.setEffectiveFrom(blankToNull(rule.getEffectiveFrom()));
        rule.setEffectiveTo(blankToNull(rule.getEffectiveTo()));
        if (rule.getEffectiveFrom() != null) parseDate(rule.getEffectiveFrom(), "生效起");
        if (rule.getEffectiveTo() != null) parseDate(rule.getEffectiveTo(), "生效止");
        if (rule.getEffectiveFrom() != null && rule.getEffectiveTo() != null
                && LocalDate.parse(rule.getEffectiveFrom()).isAfter(LocalDate.parse(rule.getEffectiveTo()))) {
            throw new BizException(ErrorCode.PARAM_INVALID, "生效起不能晚于生效止");
        }
    }

    private LocalDate parseDate(String value, String label) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, label + "必须为 YYYY-MM-DD 格式");
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 删除规则（逻辑删除）。
     *
     * @param id 规则 ID
     */
    @Transactional
    public void delete(Long id) {
        ArArchiveRule rule = new ArArchiveRule();
        rule.setId(id);
        rule.setDelFlag(1);
        ruleMapper.updateById(rule);
    }

    /**
     * 规则列表。
     *
     * @param bizType 业务类型（可空＝全部）
     * @return 规则列表
     */
    public List<ArArchiveRule> list(String bizType) {
        LambdaQueryWrapper<ArArchiveRule> qw = new LambdaQueryWrapper<>();
        if (bizType != null && !bizType.isBlank()) {
            qw.eq(ArArchiveRule::getBizType, bizType);
        }
        return ruleMapper.selectList(qw.orderByDesc(ArArchiveRule::getId));
    }
}
