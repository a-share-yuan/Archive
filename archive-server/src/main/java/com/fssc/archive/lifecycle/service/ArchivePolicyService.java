package com.fssc.archive.lifecycle.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.lifecycle.service.ArchiveLifecycleService;
import com.fssc.archive.rule.service.ArchiveRuleService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 《会计档案管理办法》（财政部 国家档案局令第79号）政策判定服务。
 *
 * <p>依据过渡条款及第八、九条判定电子归档条件，决定采用电子单套制还是纸质双套制。</p>
 *
 * <p><b>为什么要单独成服务</b>：政策判定不是"按年度填个字段"——
 * 它决定后续整条流水线走电子单套制还是纸质双套制：
 * <ul>
 *   <li>2014 年前形成的会计资料：一律按原《管理办法》归档（LEGACY_PAPER）</li>
 *   <li>施行前已用信息技术且符合《企业会计信息化工作规范》（财会〔2013〕20号），
 *       且满足第八条、第九条归档条件的：可仅以电子形式归档（ELECTRONIC_ONLY）</li>
 *   <li>仅以电子形式保存：原则上从一个完整会计年度年初开始执行（FULL_YEAR 校验）</li>
 * </ul>
 *
 * <p>判定结果写入 {@code ar_submission.policy_mode} 并逐条留痕到 {@code ar_policy_check}，
 * 供审计核对"为什么这卷走电子单套制"。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchivePolicyService {

    /** 《管理办法》施行日期节点：2014 年前资料按原办法 */
    private static final int PRE_2014_CUTOFF = 2014;

    /**
     * 第九条所列"可仅以电子形式归档"的必要条件（本系统能机检的四项）。
     * 人工确认项（如电子签名有效性）由 {@code manualConfirmed} 入参承接。
     */
    private static final List<String> ARTICLE9_REQUIRED = List.of(
            "电子会计档案来源真实有效",
            "会计资料形成和传输程序规范",
            "电子会计档案要素合规完整",
            "已建立防篡改与备份机制");

    private final ArchiveLifecycleService lifecycleService;
    private final ArchiveRuleService ruleService;

    /**
     * 对一个提交单做完整政策判定。
     *
     * @param archiveYear      会计年度
     * @param carrierType      PAPER / ELECTRONIC
     * @param sourceReliable   来源是否真实有效（第九条一）
     * @param processCompliant 形成传输程序是否规范（第九条二）
     * @param elementsComplete 要素是否合规完整（第九条三）
     * @param tamperProof      是否已建防篡改与备份（第九条四）
     * @param fullYearStart    是否从完整会计年度年初开始执行
     * @param submissionId     提交单ID（留痕用）
     * @param archiveId        档案卷ID（可空，留痕用）
     * @return 判定结论（含模式、命中条款、保管年限、理由）
     */
    public PolicyDecision decide(Integer archiveYear, String carrierType,
                                 boolean sourceReliable, boolean processCompliant,
                                 boolean elementsComplete, boolean tamperProof,
                                 boolean fullYearStart, Long submissionId, Long archiveId) {
        if (archiveYear == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺会计年度，无法适用79号令政策");
        }

        List<PolicyHit> hits = new ArrayList<>();
        String mode;

        // ── 条款一：2014 年前形成的会计资料一律按原办法归档 ──
        boolean pre2014 = archiveYear < PRE_2014_CUTOFF;
        record(hits, archiveId, submissionId, "PRE_2014", pre2014,
                Map.of("archiveYear", archiveYear,
                        "rule", "2014年以前形成的会计资料一律按照原《管理办法》的规定归档保管"));

        if (pre2014) {
            mode = ArchiveLifecycleService.LEGACY_PAPER;
        } else {
            // ── 条款二：第八/九条 仅以电子形式归档条件 ──
            boolean art8 = "ELECTRONIC".equalsIgnoreCase(carrierType == null ? "" : carrierType);
            boolean art9 = art8 && sourceReliable && processCompliant && elementsComplete && tamperProof;
            record(hits, archiveId, submissionId, "ELECTRONIC_ART8", art8,
                    Map.of("carrierType", carrierType,
                            "rule", "第八条：电子会计档案归档范围应符合规定"));
            record(hits, archiveId, submissionId, "ELECTRONIC_ART9", art9,
                    Map.of("sourceReliable", sourceReliable,
                            "processCompliant", processCompliant,
                            "elementsComplete", elementsComplete,
                            "tamperProof", tamperProof,
                            "required", ARTICLE9_REQUIRED,
                            "rule", "第九条：同时满足条件可仅以电子形式归档"));

            // ── 条款三：仅电子保存从完整会计年度年初起执行 ──
            boolean fullYear = !art9 || fullYearStart; // 非仅电子模式不受此约束
            record(hits, archiveId, submissionId, "FULL_YEAR", fullYear,
                    Map.of("fullYearStart", fullYearStart,
                            "rule", "仅以电子形式保存原则上应从一个完整会计年度的年初开始执行"));

            if (!fullYear) {
                // 未从完整年度年初执行 → 混合模式，不批准电子单套制
                mode = ArchiveLifecycleService.DUAL;
            } else if (art9) {
                mode = ArchiveLifecycleService.ELECTRONIC_ONLY;
            } else if (art8) {
                // 电子载体但第九条条件不全 → 电子件仍要纸质备份
                mode = ArchiveLifecycleService.DUAL;
            } else {
                mode = ArchiveLifecycleService.PAPER;
            }
        }

        int retention = ruleService.retentionYearsOf("BILL");
        PolicyDecision d = new PolicyDecision();
        d.archiveYear = archiveYear;
        d.mode = mode;
        d.modeLabel = modeLabel(mode);
        d.retentionYears = retention;
        d.hits = hits;
        d.allowedCarrier = ArchiveLifecycleService.ELECTRONIC_ONLY.equals(mode)
                ? "ELECTRONIC_ONLY" : "PAPER_OR_ELECTRONIC";
        d.reason = buildReason(mode, pre2014, archiveYear);
        log.info("[79号令判定] 年度={} 载体={} → 模式={}（{}）", archiveYear, carrierType, mode, d.reason);
        return d;
    }

    private void record(List<PolicyHit> hits, Long archiveId, Long submissionId,
                        String ruleCode, boolean matched, Map<String, Object> evidence) {
        hits.add(new PolicyHit(ruleCode, matched, evidence));
        lifecycleService.recordPolicyCheck(archiveId, submissionId, ruleCode, matched,
                toJson(evidence));
    }

    private static String buildReason(String mode, boolean pre2014, int year) {
        return switch (mode) {
            case ArchiveLifecycleService.LEGACY_PAPER ->
                    year + " 年 < 2014，按原《管理办法》归档保管（PPT第1页条款一）";
            case ArchiveLifecycleService.ELECTRONIC_ONLY ->
                    "满足第八/九条条件且自完整会计年度年初执行，可仅以电子形式归档（条款二）";
            case ArchiveLifecycleService.DUAL ->
                    "电子件存在但未同时满足仅电子归档条件，采用电子+纸质双套制";
            case ArchiveLifecycleService.PAPER ->
                    "纸质载体，按传统归档流程管理";
            default -> "未识别政策模式";
        };
    }

    private static String modeLabel(String mode) {
        return switch (mode) {
            case ArchiveLifecycleService.LEGACY_PAPER -> "2014年前·原办法";
            case ArchiveLifecycleService.ELECTRONIC_ONLY -> "仅电子归档（单套制）";
            case ArchiveLifecycleService.DUAL -> "双套制（电子+纸质）";
            case ArchiveLifecycleService.PAPER -> "纸质归档";
            default -> mode;
        };
    }

    /** 极简 JSON 序列化，不引三方依赖。 */
    private static String toJson(Map<String, Object> m) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.getKey()).append("\":");
            Object v = e.getValue();
            if (v instanceof Number || v instanceof Boolean) {
                sb.append(v);
            } else if (v instanceof List<?> list) {
                sb.append('[');
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) sb.append(',');
                    sb.append('"').append(String.valueOf(list.get(i))).append('"');
                }
                sb.append(']');
            } else {
                sb.append('"').append(String.valueOf(v == null ? "" : v)
                        .replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
            }
        }
        return sb.append('}').toString();
    }

    /** 判定结论 DTO */
    public static class PolicyDecision {
        public Integer archiveYear;
        public String mode;
        public String modeLabel;
        public int retentionYears;
        public String allowedCarrier;
        public String reason;
        public List<PolicyHit> hits;
    }

    /** 单条政策命中记录 */
    public static class PolicyHit {
        public final String ruleCode;
        public final boolean matched;
        public final Map<String, Object> evidence;

        public PolicyHit(String ruleCode, boolean matched, Map<String, Object> evidence) {
            this.ruleCode = ruleCode;
            this.matched = matched;
            this.evidence = evidence;
        }
    }
}
