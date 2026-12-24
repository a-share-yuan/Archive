package com.fssc.archive.rule.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.rule.entity.ArArchiveNoRule;
import com.fssc.archive.rule.mapper.ArArchiveNoRuleMapper;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ArchiveNoService {

    private static final Pattern TOKEN = Pattern.compile("\\{([A-Z_]+)}");
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Set<String> TOKENS = Set.of("FOND", "CATALOG", "YEAR", "RETENTION", "VOLUME", "ITEM");

    private final ArArchiveNoRuleMapper ruleMapper;
    private final OpArchiveMapper archiveMapper;

    public String next(OpArchive archive) {
        return next(archive, 0);
    }

    public String next(OpArchive archive, long retryOffset) {
        ArArchiveNoRule rule = resolve(archive.getArchiveType());
        if (rule == null) {
            String prefix = "DA-" + LocalDate.now().format(DAY) + "-";
            return prefix + String.format("%04d", maxSequence(prefix) + 1 + retryOffset);
        }
        String template = volumeTemplate(validate(rule.getTemplate()));
        String prefix = template.replace("{VOLUME}", "");
        long sequence = maxSequence(render(prefix, rule, archive, null, null)) + 1 + retryOffset;
        String archiveNo = render(template, rule, archive, sequence, null);
        ensureLength(archiveNo, 64, "卷级档号");
        return archiveNo;
    }

    public String itemNo(OpArchive archive, int itemNo) {
        String fallback = archive.getArchiveNo() + "-" + String.format("%04d", itemNo);
        ArArchiveNoRule rule = resolve(archive.getArchiveType());
        if (rule == null || !rule.getTemplate().contains("{ITEM}")) {
            return fallback;
        }
        String template = validate(rule.getTemplate());
        String volumeSequence = extractVolumeSequence(archive, rule, template);
        if (volumeSequence == null) {
            return fallback;
        }
        String archiveNo = render(template, rule, archive, Long.parseLong(volumeSequence), itemNo);
        ensureLength(archiveNo, 128, "件级档号");
        return archiveNo;
    }

    public List<ArArchiveNoRule> list(String bizType) {
        LambdaQueryWrapper<ArArchiveNoRule> query = new LambdaQueryWrapper<>();
        if (bizType != null && !bizType.isBlank()) {
            query.eq(ArArchiveNoRule::getBizType, bizType);
        }
        return ruleMapper.selectList(query.orderByDesc(ArArchiveNoRule::getPriority).orderByDesc(ArArchiveNoRule::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public Long save(ArArchiveNoRule rule) {
        if (rule == null || rule.getRuleCode() == null || !rule.getRuleCode().matches("[A-Za-z0-9_-]{2,64}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "规则编码须为 2-64 位字母、数字、下划线或短横线");
        }
        if (rule.getRuleName() == null || rule.getRuleName().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写规则名称");
        }
        String template = validate(rule.getTemplate());
        OpArchive sample = new OpArchive();
        sample.setArchiveYear(2026);
        sample.setRetentionYears(30);
        ensureLength(render(template, rule, sample, 1L, 1), 128, "件级档号");
        ensureLength(render(volumeTemplate(template), rule, sample, 1L, null), 64, "卷级档号");
        rule.setRuleCode(rule.getRuleCode().trim());
        rule.setRuleName(rule.getRuleName().trim());
        rule.setBizType(rule.getBizType() == null || rule.getBizType().isBlank() ? null : rule.getBizType().trim());
        rule.setFondNo(blankToDefault(rule.getFondNo(), "00"));
        rule.setCatalogNo(blankToDefault(rule.getCatalogNo(), "01"));
        rule.setEnabled(rule.getEnabled() == null || rule.getEnabled());
        rule.setPriority(rule.getPriority() == null ? 0 : rule.getPriority());
        rule.setTenantId(TenantContext.getTenantId());
        if (rule.getId() == null) {
            ruleMapper.insert(rule);
        } else {
            ruleMapper.updateById(rule);
        }
        return rule.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        ruleMapper.hardDelete(id);
    }

    public String preview(String template, String bizType, Integer year, Integer retentionYears,
                          String fondNo, String catalogNo) {
        ArArchiveNoRule rule = new ArArchiveNoRule();
        rule.setTemplate(template);
        rule.setFondNo(fondNo);
        rule.setCatalogNo(catalogNo);
        OpArchive archive = new OpArchive();
        archive.setArchiveType(bizType);
        archive.setArchiveYear(year == null ? LocalDate.now().getYear() : year);
        archive.setRetentionYears(retentionYears == null ? 30 : retentionYears);
        String preview = render(validate(template), rule, archive, 1L, 1);
        ensureLength(preview, 128, "件级档号");
        return preview;
    }

    private String extractVolumeSequence(OpArchive archive, ArArchiveNoRule rule, String template) {
        String volumeTemplate = volumeTemplate(template);
        StringBuilder regex = new StringBuilder("^");
        Matcher matcher = TOKEN.matcher(volumeTemplate);
        int end = 0;
        while (matcher.find()) {
            regex.append(Pattern.quote(volumeTemplate.substring(end, matcher.start())));
            String token = matcher.group(1);
            if ("VOLUME".equals(token)) {
                regex.append("(\\d+)");
            } else {
                regex.append(Pattern.quote(renderToken(token, rule, archive, null, null)));
            }
            end = matcher.end();
        }
        regex.append(Pattern.quote(volumeTemplate.substring(end))).append("$");
        Matcher match = Pattern.compile(regex.toString()).matcher(archive.getArchiveNo() == null ? "" : archive.getArchiveNo());
        return match.find() ? match.group(1) : null;
    }

    private void ensureLength(String archiveNo, int maxLength, String label) {
        if (archiveNo.length() > maxLength) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "生成" + label + "超过 " + maxLength + " 字，请缩短模板或配置值");
        }
    }

    private ArArchiveNoRule resolve(String archiveType) {
        ArArchiveNoRule exact = ArchiveDatabaseDialect.selectFirst(ruleMapper,
                new LambdaQueryWrapper<ArArchiveNoRule>()
                        .eq(ArArchiveNoRule::getBizType, archiveType)
                        .eq(ArArchiveNoRule::getEnabled, true)
                        .orderByDesc(ArArchiveNoRule::getPriority)
                        .orderByDesc(ArArchiveNoRule::getId));
        if (exact != null) return exact;
        return ArchiveDatabaseDialect.selectFirst(ruleMapper,
                new LambdaQueryWrapper<ArArchiveNoRule>()
                        .isNull(ArArchiveNoRule::getBizType)
                        .eq(ArArchiveNoRule::getEnabled, true)
                        .orderByDesc(ArArchiveNoRule::getPriority)
                        .orderByDesc(ArArchiveNoRule::getId));
    }

    private String validate(String template) {
        if (template == null || !template.contains("{VOLUME}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档号模板必须包含 {VOLUME} 占位符");
        }
        if (template.length() > 300 || template.contains("%") || template.contains("_")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档号模板不能超过 300 字且不能包含 % 或 _");
        }
        Matcher matcher = TOKEN.matcher(template);
        while (matcher.find()) {
            String token = matcher.group(1);
            if (!TOKENS.contains(token)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "不支持的档号占位符：{" + token + "}");
            }
        }
        String literals = template.replaceAll("\\{(?:FOND|CATALOG|YEAR|RETENTION|VOLUME|ITEM)}", "");
        if (literals.contains("{") || literals.contains("}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档号模板包含不支持的占位符");
        }
        return template;
    }

    private String volumeTemplate(String template) {
        return template.replaceAll("(?:[-_]?\\{ITEM\\}|\\{ITEM\\}[-_]?)", "");
    }

    private String render(String template, ArArchiveNoRule rule, OpArchive archive, Long volume, Integer item) {
        Matcher matcher = TOKEN.matcher(template);
        StringBuilder rendered = new StringBuilder();
        int end = 0;
        while (matcher.find()) {
            rendered.append(template, end, matcher.start());
            rendered.append(renderToken(matcher.group(1), rule, archive, volume, item));
            end = matcher.end();
        }
        rendered.append(template.substring(end));
        return rendered.toString();
    }

    private String renderToken(String token, ArArchiveNoRule rule, OpArchive archive, Long volume, Integer item) {
        return switch (token) {
            case "FOND" -> blankToDefault(rule.getFondNo(), "00");
            case "CATALOG" -> blankToDefault(rule.getCatalogNo(), "01");
            case "YEAR" -> String.valueOf(archive.getArchiveYear());
            case "RETENTION" -> (archive.getRetentionYears() == null ? 0 : archive.getRetentionYears()) + "Y";
            case "VOLUME" -> volume == null ? "" : String.format("%04d", volume);
            case "ITEM" -> item == null ? "" : String.format("%04d", item);
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "不支持的档号占位符：{" + token + "}");
        };
    }

    private long maxSequence(String prefix) {
        QueryWrapper<OpArchive> query = new QueryWrapper();
        query.select("MAX(archive_no) AS max_no").likeRight("archive_no", prefix);
        List<Map<String, Object>> rows = archiveMapper.selectMaps(query);
        if (rows.isEmpty() || rows.get(0) == null || rows.get(0).get("max_no") == null) return 0;
        String max = String.valueOf(rows.get(0).get("max_no"));
        String tail = max.substring(prefix.length());
        return tail.matches("\\d+") ? Long.parseLong(tail) : 0;
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
