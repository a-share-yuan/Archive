package com.fssc.archive.rule.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.rule.entity.ArArchiveNoRule;
import com.fssc.archive.rule.mapper.ArArchiveNoRuleMapper;

class ArchiveNoServiceTest {

    @BeforeAll
    static void initTableInfo() {
        initTableInfo(ArArchiveNoRuleMapper.class, ArArchiveNoRule.class);
        initTableInfo(OpArchiveMapper.class, OpArchive.class);
    }

    private static void initTableInfo(Class<?> mapperType, Class<?> entityType) {
        org.apache.ibatis.builder.MapperBuilderAssistant assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        assistant.setCurrentNamespace(mapperType.getName());
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, entityType);
    }

    @Test
    void rendersConfiguredTemplateAndContinuesReadableSequence() {
        ArArchiveNoRuleMapper ruleMapper = mock(ArArchiveNoRuleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(ruleMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(rule()));
        when(archiveMapper.selectMaps(any())).thenReturn(List.of(Map.of("max_no", "00-01-2026-30Y-0007")));
        ArchiveNoService service = new ArchiveNoService(ruleMapper, archiveMapper);

        assertEquals("00-01-2026-30Y-0008", service.next(archive()));
    }

    @Test
    void startsAtOneWhenAggregateRowIsNull() {
        ArArchiveNoRuleMapper ruleMapper = mock(ArArchiveNoRuleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(ruleMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(rule()));
        when(archiveMapper.selectMaps(any())).thenReturn(Collections.singletonList(null));
        ArchiveNoService service = new ArchiveNoService(ruleMapper, archiveMapper);

        assertEquals("00-01-2026-30Y-0001", service.next(archive()));
    }

    @Test
    void stripsItemTokenFromVolumeAndRendersItemNumber() {
        ArArchiveNoRuleMapper ruleMapper = mock(ArArchiveNoRuleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(ruleMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(rule(true)));
        when(archiveMapper.selectMaps(any())).thenReturn(List.of(Map.of("max_no", "00-01-2026-30Y-0007")));
        ArchiveNoService service = new ArchiveNoService(ruleMapper, archiveMapper);
        OpArchive archive = archive();
        archive.setArchiveNo("00-01-2026-30Y-0007");

        assertEquals("00-01-2026-30Y-0008", service.next(archive));
        assertEquals("00-01-2026-30Y-0007-0003", service.itemNo(archive, 3));
    }

    @Test
    void usesReadableDailyFallbackWhenNoRuleMatches() {
        ArArchiveNoRuleMapper ruleMapper = mock(ArArchiveNoRuleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(ruleMapper.selectPage(any(Page.class), any())).thenReturn(Page.of(1, 1));
        String prefix = "DA-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-";
        when(archiveMapper.selectMaps(any())).thenReturn(List.of(Map.of("max_no", prefix + "0007")));
        ArchiveNoService service = new ArchiveNoService(ruleMapper, archiveMapper);

        assertEquals(prefix + "0008", service.next(archive()));
    }

    @Test
    void advancesReadableSequenceOnCollisionRetry() {
        ArArchiveNoRuleMapper ruleMapper = mock(ArArchiveNoRuleMapper.class);
        OpArchiveMapper archiveMapper = mock(OpArchiveMapper.class);
        when(ruleMapper.selectPage(any(Page.class), any())).thenReturn(singlePage(rule()));
        when(archiveMapper.selectMaps(any())).thenReturn(List.of(Map.of("max_no", "00-01-2026-30Y-0007")));
        ArchiveNoService service = new ArchiveNoService(ruleMapper, archiveMapper);

        assertEquals("00-01-2026-30Y-0009", service.next(archive(), 1));
    }

    @Test
    void rejectsTemplateWithoutVolumeToken() {
        ArchiveNoService service = new ArchiveNoService(mock(ArArchiveNoRuleMapper.class),
                mock(OpArchiveMapper.class));
        assertThrows(BizException.class, () -> service.preview("{YEAR}-{SEQ}", "VOUCHER", 2026, 30, "00", "01"));
    }

    @Test
    void rejectsUnknownPlaceholder() {
        ArchiveNoService service = new ArchiveNoService(mock(ArArchiveNoRuleMapper.class),
                mock(OpArchiveMapper.class));
        assertThrows(BizException.class, () -> service.preview("{YEAR}-{VOLUME}-{SEQ}", "VOUCHER", 2026, 30, "00", "01"));
    }

    private static Page<ArArchiveNoRule> singlePage(ArArchiveNoRule row) {
        Page<ArArchiveNoRule> page = Page.of(1, 1);
        page.setRecords(List.of(row));
        return page;
    }

    private static ArArchiveNoRule rule() {
        return rule(false);
    }

    private static ArArchiveNoRule rule(boolean withItem) {
        ArArchiveNoRule rule = new ArArchiveNoRule();
        rule.setTemplate("{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}" + (withItem ? "-{ITEM}" : ""));
        rule.setFondNo("00");
        rule.setCatalogNo("01");
        return rule;
    }

    private static OpArchive archive() {
        OpArchive archive = new OpArchive();
        archive.setArchiveType("VOUCHER");
        archive.setArchiveYear(2026);
        archive.setRetentionYears(30);
        return archive;
    }
}
