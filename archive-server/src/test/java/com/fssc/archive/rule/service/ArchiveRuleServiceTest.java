package com.fssc.archive.rule.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.rule.entity.ArArchiveRule;
import com.fssc.archive.rule.mapper.ArArchiveRuleMapper;

class ArchiveRuleServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        assistant.setCurrentNamespace(ArArchiveRuleMapper.class.getName());
        TableInfoHelper.initTableInfo(assistant, ArArchiveRule.class);
    }

    @BeforeEach
    void setTenant() {
        TenantContext.set(1L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void resolveBoundsBothQueriesByTodayAndFallsBackToAll() {
        ArArchiveRule fallback = rule(9L, "ALL");
        when(ruleMapper.selectList(any())).thenReturn(List.of()).thenReturn(List.of(fallback));

        assertSame(fallback, service().resolve("INVOICE"));

        ArgumentCaptor<LambdaQueryWrapper<ArArchiveRule>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(ruleMapper, times(2)).selectList(captor.capture());
        for (LambdaQueryWrapper<ArArchiveRule> query : captor.getAllValues()) {
            String sql = query.getSqlSegment();
            assertTrue(sql.contains("effective_from"));
            assertTrue(sql.contains("effective_to"));
            assertTrue(query.getParamNameValuePairs().containsValue(LocalDate.now().toString()));
        }
    }

    @Test
    void createNormalizesBlankDatesToLongTerm() {
        ArArchiveRule rule = rule(null, "VOUCHER");
        rule.setEffectiveFrom("  ");
        rule.setEffectiveTo("");

        service().create(rule);

        assertNull(rule.getEffectiveFrom());
        assertNull(rule.getEffectiveTo());
        verify(ruleMapper).insert(rule);
    }

    @Test
    void createRejectsReversedEffectivePeriod() {
        ArArchiveRule rule = rule(null, "VOUCHER");
        rule.setEffectiveFrom("2026-11-26");
        rule.setEffectiveTo("2026-11-25");

        assertThrows(BizException.class, () -> service().create(rule));
    }

    @Test
    void updateCanClearEffectiveEndDate() throws NoSuchFieldException {
        ArArchiveRule rule = rule(3L, "VOUCHER");
        rule.setEffectiveTo("  ");

        service().update(rule);

        assertNull(rule.getEffectiveTo());
        verify(ruleMapper).updateById(rule);
        assertEquals(FieldStrategy.ALWAYS,
                ArArchiveRule.class.getDeclaredField("effectiveFrom").getAnnotation(TableField.class).updateStrategy());
        assertEquals(FieldStrategy.ALWAYS,
                ArArchiveRule.class.getDeclaredField("effectiveTo").getAnnotation(TableField.class).updateStrategy());
    }

    private ArchiveRuleService service() {
        return new ArchiveRuleService(ruleMapper);
    }

    private static ArArchiveRule rule(Long id, String bizType) {
        ArArchiveRule rule = new ArArchiveRule();
        rule.setId(id);
        rule.setBizType(bizType);
        rule.setRetentionYears(30);
        rule.setEnabled(true);
        return rule;
    }

    private final ArArchiveRuleMapper ruleMapper = mock(ArArchiveRuleMapper.class);
}
