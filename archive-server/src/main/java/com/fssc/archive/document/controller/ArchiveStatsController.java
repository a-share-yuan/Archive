package com.fssc.archive.document.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.annotation.RequiresPerm;

import lombok.RequiredArgsConstructor;

/**
 * 档案统计分析端点（看板数据源）。
 *
 * <p>原看板只有四个计数指标，看不出「归档时效在变好还是变差」「档案结构是否失衡」
 * 「到期压力集中在哪一年」。这里补三组聚合：类型结构、近 N 个月归档趋势、到期分布。</p>
 *
 * <p>所有聚合都由数据库 GROUP BY 完成（不把全表拉回内存），租户隔离由全局拦截器追加条件。</p>
 */
@RestController
@RequestMapping("/api/tenant/archive/stats")
@RequiredArgsConstructor
public class ArchiveStatsController {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final OpArchiveMapper archiveMapper;

    /**
     * 看板总览。
     *
     * @param months 归档趋势回溯月数（默认 6，最大 24）
     */
    @GetMapping("/overview")
    @RequiresPerm("compliance:archive:list")
    public Result<Map<String, Object>> overview(@RequestParam(defaultValue = "6") int months) {
        int span = Math.max(1, Math.min(24, months));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", archiveMapper.selectCount(null));
        out.put("byType", group("archive_type", null));
        out.put("byStatus", group("archive_status", null));
        out.put("byCarrier", group("carrier_type", null));
        out.put("monthly", monthlyTrend(span));
        out.put("expiry", expiryDistribution());
        return Result.success(out);
    }

    /** 单列 GROUP BY 计数，返回 [{k,v}]。 */
    private List<Map<String, Object>> group(String column, String where) {
        QueryWrapper<OpArchive> qw = new QueryWrapper<>();
        qw.select(column + " AS k", "COUNT(*) AS v");
        if (where != null) {
            qw.apply(where);
        }
        qw.groupBy(column);
        qw.orderByDesc("v");
        List<Map<String, Object>> rows = archiveMapper.selectMaps(qw);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            Object k = columnValue(r, "k");
            item.put("key", k == null ? "UNKNOWN" : String.valueOf(k));
            item.put("value", toLong(columnValue(r, "v")));
            out.add(item);
        }
        return out;
    }

    /**
     * 近 N 个月归档趋势（按月统计归档时间）。
     *
     * <p>缺月补 0：让图表看到"某月没有归档"这个事实，而不是折线直接跳过断点。</p>
     */
    private List<Map<String, Object>> monthlyTrend(int months) {
        YearMonth end = YearMonth.now();
        YearMonth start = end.minusMonths(months - 1L);
        LocalDateTime from = start.atDay(1).atStartOfDay();

        QueryWrapper<OpArchive> qw = new QueryWrapper<>();
        qw.select("EXTRACT(YEAR FROM archived_at) AS y", "EXTRACT(MONTH FROM archived_at) AS m", "COUNT(*) AS v")
                .isNotNull("archived_at")
                .ge("archived_at", from)
                .groupBy("EXTRACT(YEAR FROM archived_at)", "EXTRACT(MONTH FROM archived_at)");
        Map<String, Long> counted = new LinkedHashMap<>();
        for (Map<String, Object> r : archiveMapper.selectMaps(qw)) {
            if (columnValue(r, "y") != null && columnValue(r, "m") != null) {
                YearMonth ym = YearMonth.of(Math.toIntExact(toLong(columnValue(r, "y"))),
                        Math.toIntExact(toLong(columnValue(r, "m"))));
                counted.put(ym.toString(), toLong(columnValue(r, "v")));
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < months; i++) {
            YearMonth ym = start.plusMonths(i);
            String key = ym.atDay(1).format(MONTH_FMT);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("value", counted.getOrDefault(key, 0L));
            out.add(item);
        }
        return out;
    }

    /**
     * 到期分布：已到期 / 30 天内到期 / 90 天内到期 / 90 天以上。
     *
     * <p>已到期单独统计（不设下界），否则"已经过期但还没销毁"的卷会被漏掉——
     * 这类恰恰是处置流程最该先看到的。</p>
     */
    private Map<String, Object> expiryDistribution() {
        LocalDate today = LocalDate.now();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("expired", countDestroyBefore(today.plusDays(1)));
        out.put("within30", countDestroyBetween(today, today.plusDays(30)));
        out.put("within90", countDestroyBetween(today.plusDays(31), today.plusDays(90)));
        out.put("beyond90", countDestroyAfter(today.plusDays(90)));
        return out;
    }

    private long countDestroyBefore(LocalDate d) {
        QueryWrapper<OpArchive> qw = new QueryWrapper<>();
        qw.isNotNull("destroy_date").lt("destroy_date", d);
        return archiveMapper.selectCount(qw);
    }

    private long countDestroyBetween(LocalDate from, LocalDate to) {
        QueryWrapper<OpArchive> qw = new QueryWrapper<>();
        qw.isNotNull("destroy_date").ge("destroy_date", from).le("destroy_date", to);
        return archiveMapper.selectCount(qw);
    }

    private long countDestroyAfter(LocalDate d) {
        QueryWrapper<OpArchive> qw = new QueryWrapper<>();
        qw.isNotNull("destroy_date").gt("destroy_date", d);
        return archiveMapper.selectCount(qw);
    }

    private static Object columnValue(Map<String, Object> row, String name) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (name.equalsIgnoreCase(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static long toLong(Object v) {
        if (v == null) {
            return 0L;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(v));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
