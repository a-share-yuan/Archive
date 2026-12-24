package com.fssc.archive.inbound.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.entity.ArVoucherReconcile;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.inbound.mapper.ArVoucherReconcileMapper;
import com.fssc.archive.inbound.service.VoucherChangeLogService.BizType;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.VoucherBrief;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 票面 / 入账一致性比对。
 *
 * <p>解决的具体问题：票面（电子凭证结构化要素）与会计入账（凭证摘要）是两份数据，
 * 过去只存不比对——票面 1 万、凭证 10 万也能直接归档。本服务把比对做成可复跑的规则集，
 * 结果为 {@code DIFF} 且未经人工处置的凭证，归档时被拦下。</p>
 *
 * <p><b>三条规则的取舍</b>（宁缺勿滥，不做没有数据支撑的规则）：</p>
 * <ul>
 *   <li>{@code VOUCHER_EXISTS}：能否取到会计凭证。取不到记 SKIP（可能未过账或桥接不可用），
 *       <b>不判 DIFF</b>——环境问题不该伪装成数据问题，否则会把正常归档全卡死。</li>
 *   <li>{@code AMOUNT_MATCH}：票面价税合计 vs 凭证金额，容差 0.01。这是硬规则。</li>
 *   <li>{@code PERIOD_MATCH}：发票日期不得晚于凭证会计期间（跨期入账提示），硬规则只在「晚于」时 DIFF。</li>
 * </ul>
 *
 * <p>核对结果按「规则 + 处置 + 归档闸」三段落账。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoucherReconcileService {

    public static final String RULE_VOUCHER_EXISTS = "VOUCHER_EXISTS";
    public static final String RULE_AMOUNT_MATCH = "AMOUNT_MATCH";
    public static final String RULE_PERIOD_MATCH = "PERIOD_MATCH";

    public static final String PASS = "PASS";
    public static final String DIFF = "DIFF";
    public static final String SKIP = "SKIP";

    public static final String UNCHECKED = "UNCHECKED";
    public static final String MATCH = "MATCH";
    public static final String CONFIRMED = "CONFIRMED";

    private static final String HANDLE_PENDING = "PENDING";
    private static final String HANDLE_CONFIRMED = "CONFIRMED";
    private static final String HANDLE_IGNORED = "IGNORED";
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.01");

    private final ArVoucherReconcileMapper reconcileMapper;
    private final ArStandardVoucherMapper standardVoucherMapper;
    private final ArEInvoiceMapper eInvoiceMapper;
    private final AccountingSystemPort accounting;

    /** 比对结论。 */
    public record Outcome(String status, List<ArVoucherReconcile> rules) {
    }

    /**
     * 对一张凭证跑全部规则并落库，返回结论。
     *
     * <p>标准凭证以「价税合计 = 金额 + 税额」为票面金额；数电票直接取价税合计。
     * 会计系统异常不抛出，降级为 SKIP 并写 message，保证不阻断入站主链路。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Outcome run(BizType type, Long bizId) {
        String voucherNo;
        BigDecimal invoiceAmount;
        LocalDate invoiceDate;
        if (type == BizType.STANDARD_VOUCHER) {
            ArStandardVoucher row = standardVoucherMapper.selectById(bizId);
            if (row == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "电子凭证不存在：" + bizId);
            }
            voucherNo = row.getVoucherNo();
            invoiceAmount = invoiceAmountOf(row.getAmount(), row.getTaxAmount());
            invoiceDate = row.getIssueDate();
        } else {
            ArEInvoice row = eInvoiceMapper.selectById(bizId);
            if (row == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "数电票不存在：" + bizId);
            }
            voucherNo = row.getVoucherNo();
            invoiceAmount = row.getAmountInclTax() != null ? row.getAmountInclTax() : row.getTotalAmount();
            invoiceDate = row.getInvoiceDate();
        }

        VoucherBrief voucher = null;
        String lookupIssue = null;
        if (voucherNo != null && !voucherNo.isBlank()) {
            try {
                voucher = accounting.findVoucherByNo(TenantContext.getTenantId(), voucherNo);
                if (voucher == null) {
                    lookupIssue = "会计系统未返回凭证 " + voucherNo + "（可能尚未过账，或桥接不可用），本次跳过金额/期间比对";
                }
            } catch (Exception error) {
                lookupIssue = "会计系统查询异常（" + shorten(error.getMessage(), 180) + "），本次跳过金额/期间比对";
                log.warn("[票面比对] {}#{} 查询凭证 {} 失败：{}", type, bizId, voucherNo, error.getMessage());
            }
        } else {
            lookupIssue = "电子凭证未关联会计凭证号，跳过比对";
        }

        List<RuleResult> results = new ArrayList<>();
        if (voucher == null) {
            results.add(new RuleResult(RULE_VOUCHER_EXISTS, "凭证关联", null, null, SKIP, lookupIssue));
            results.add(new RuleResult(RULE_AMOUNT_MATCH, "金额一致性", null, money(invoiceAmount), SKIP, "无凭证摘要可对"));
            results.add(new RuleResult(RULE_PERIOD_MATCH, "期间一致性", null, date(invoiceDate), SKIP, "无凭证摘要可对"));
        } else {
            results.add(new RuleResult(RULE_VOUCHER_EXISTS, "凭证关联", voucher.voucherNo(), voucherNo, PASS,
                    "已取到凭证摘要（" + firstNonBlank(voucher.period(), voucher.voucherDate(), "期间未知") + "）"));

            // 规则二：金额
            String expectedAmount = money(voucher.amount());
            String actualAmount = money(invoiceAmount);
            if (voucher.amount() == null || invoiceAmount == null) {
                results.add(new RuleResult(RULE_AMOUNT_MATCH, "金额一致性", expectedAmount, actualAmount, SKIP,
                        "凭证金额或票面金额缺失，无法比对"));
            } else {
                BigDecimal gap = voucher.amount().subtract(invoiceAmount).abs();
                boolean match = gap.compareTo(AMOUNT_TOLERANCE) <= 0;
                results.add(new RuleResult(RULE_AMOUNT_MATCH, "金额一致性", expectedAmount, actualAmount,
                        match ? PASS : DIFF,
                        match ? "差额 " + gap.toPlainString() + "，在容差 0.01 内"
                                : "票面与入账金额不一致，差额 " + gap.toPlainString() + "（容差 0.01）"));
            }

            // 规则三：期间
            String expectedPeriod = voucher.period();
            String actualPeriod = invoiceDate == null ? null : YearMonth.from(invoiceDate).toString();
            if (expectedPeriod == null || expectedPeriod.isBlank() || invoiceDate == null) {
                results.add(new RuleResult(RULE_PERIOD_MATCH, "期间一致性", expectedPeriod, actualPeriod, SKIP,
                        "会计期间或开票日期缺失，无法比对"));
            } else if (actualPeriod.compareTo(expectedPeriod.trim()) > 0) {
                results.add(new RuleResult(RULE_PERIOD_MATCH, "期间一致性", expectedPeriod, actualPeriod, DIFF,
                        "开票期间晚于凭证会计期间，疑似跨期入账"));
            } else {
                results.add(new RuleResult(RULE_PERIOD_MATCH, "期间一致性", expectedPeriod, actualPeriod, PASS,
                        "开票期间不晚于凭证会计期间"));
            }
        }

        List<ArVoucherReconcile> saved = new ArrayList<>();
        for (RuleResult result : results) {
            saved.add(upsert(type, bizId, result));
        }
        String overall = overallOf(saved);
        updateVoucherStatus(type, bizId, overall);
        log.info("[票面比对] {}#{} → {}（{} 条规则）", type, bizId, overall, saved.size());
        return new Outcome(overall, saved);
    }

    /** 某张凭证的比对结果明细。 */
    public List<ArVoucherReconcile> list(BizType type, Long bizId) {
        return reconcileMapper.selectList(new LambdaQueryWrapper<ArVoucherReconcile>()
                .eq(ArVoucherReconcile::getBizType, type.name())
                .eq(ArVoucherReconcile::getBizId, bizId)
                .orderByAsc(ArVoucherReconcile::getRuleCode));
    }

    /**
     * 处置差异：CONFIRM=确认差异属实并知悉；IGNORE=忽略（规则不适用于本笔）。
     * 处置后该凭证不再阻断归档，但比对行与处置痕迹永久保留。
     */
    @Transactional(rollbackFor = Exception.class)
    public Outcome handle(BizType type, Long bizId, String action, String remark) {
        String normalized = action == null ? "" : action.trim().toUpperCase();
        if (!"CONFIRM".equals(normalized) && !"IGNORE".equals(normalized)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "处置动作仅支持 CONFIRM 或 IGNORE");
        }
        if (remark == null || remark.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "处置差异必须填写说明（谁批准、依据什么）");
        }
        Long userId = UserContext.get() == null ? null : UserContext.get().getUserId();
        LocalDateTime now = LocalDateTime.now();
        int updated = reconcileMapper.update(null, new LambdaUpdateWrapper<ArVoucherReconcile>()
                .eq(ArVoucherReconcile::getBizType, type.name())
                .eq(ArVoucherReconcile::getBizId, bizId)
                .eq(ArVoucherReconcile::getStatus, DIFF)
                .set(ArVoucherReconcile::getHandledStatus,
                        "CONFIRM".equals(normalized) ? HANDLE_CONFIRMED : HANDLE_IGNORED)
                .set(ArVoucherReconcile::getHandledBy, userId)
                .set(ArVoucherReconcile::getHandledAt, now)
                .set(ArVoucherReconcile::getHandleRemark, shorten(remark.trim(), 256)));
        if (updated == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "当前没有待处置的差异行，无需处置");
        }
        List<ArVoucherReconcile> rows = list(type, bizId);
        updateVoucherStatus(type, bizId, overallOf(rows));
        log.info("[票面比对] {}#{} 差异已处置（{}）：{}", type, bizId, normalized, remark);
        return new Outcome(overallOf(rows), rows);
    }

    /** 列出与给定凭证相关的未处置差异（供归档闸与页面预警共用）。 */
    public List<String> findConflicts(Collection<Long> voucherIds, Collection<String> voucherNos) {
        Set<Long> ids = new LinkedHashSet<>();
        if (voucherIds != null) {
            for (Long id : voucherIds) {
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        Set<String> nos = new LinkedHashSet<>();
        if (voucherNos != null) {
            for (String no : voucherNos) {
                if (no != null && !no.isBlank()) {
                    nos.add(no.trim());
                }
            }
        }
        if (ids.isEmpty() && nos.isEmpty()) {
            return List.of();
        }
        List<String> conflicts = new ArrayList<>();
        conflicts.addAll(collect(ids, nos, BizType.STANDARD_VOUCHER));
        conflicts.addAll(collect(ids, nos, BizType.EINVOICE));
        return conflicts;
    }

    /**
     * 归档闸：给定凭证存在未处置的 DIFF 时阻断。
     *
     * <p>只读已落库的结论，不在归档链路里现场调会计系统——归档是事务内的写操作，
     * 不该被外部接口的抖动拖住；现场比对由入站与手工「重新比对」触发。</p>
     */
    public void assertReconciled(String archiveNo, Collection<Long> voucherIds, Collection<String> voucherNos) {
        List<String> conflicts = findConflicts(voucherIds, voucherNos);
        if (!conflicts.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "案卷 " + archiveNo + " 归档前置未满足：票面与入账不一致且未处置，"
                            + "请在「电子凭证台账」查看比对结果并处置。明细："
                            + String.join("；", conflicts));
        }
    }

    private List<String> collect(Set<Long> ids, Set<String> nos, BizType type) {
        List<String> out = new ArrayList<>();
        if (type == BizType.STANDARD_VOUCHER) {
            LambdaQueryWrapper<ArStandardVoucher> query = new LambdaQueryWrapper<ArStandardVoucher>()
                    .eq(ArStandardVoucher::getReconcileStatus, DIFF)
                    .and(wrapper -> applyKeys(wrapper, ids, nos,
                            ArStandardVoucher::getVoucherId, ArStandardVoucher::getVoucherNo));
            for (ArStandardVoucher row : standardVoucherMapper.selectList(query)) {
                out.add(firstNonBlank(row.getVoucherUniqueNo(), "凭证#" + row.getId())
                        + "（挂于凭证 " + firstNonBlank(row.getVoucherNo(), "未关联") + "）");
            }
        } else {
            LambdaQueryWrapper<ArEInvoice> query = new LambdaQueryWrapper<ArEInvoice>()
                    .eq(ArEInvoice::getReconcileStatus, DIFF)
                    .and(wrapper -> applyKeys(wrapper, ids, nos,
                            ArEInvoice::getVoucherId, ArEInvoice::getVoucherNo));
            for (ArEInvoice row : eInvoiceMapper.selectList(query)) {
                out.add("数电票 " + firstNonBlank(row.getInvoiceNo(), "#" + row.getId())
                        + "（挂于凭证 " + firstNonBlank(row.getVoucherNo(), "未关联") + "）");
            }
        }
        return out;
    }

    /** 在 and(...) 内拼 (voucher_id in ids OR voucher_no in nos)。 */
    private static <T> void applyKeys(LambdaQueryWrapper<T> wrapper, Set<Long> ids, Set<String> nos,
                                      com.baomidou.mybatisplus.core.toolkit.support.SFunction<T, Long> idColumn,
                                      com.baomidou.mybatisplus.core.toolkit.support.SFunction<T, String> noColumn) {
        boolean first = true;
        if (!ids.isEmpty()) {
            wrapper.in(idColumn, ids);
            first = false;
        }
        if (!nos.isEmpty()) {
            if (!first) {
                wrapper.or();
            }
            wrapper.in(noColumn, nos);
        }
    }

    private ArVoucherReconcile upsert(BizType type, Long bizId, RuleResult result) {
        ArVoucherReconcile existing = reconcileMapper.selectOne(new LambdaQueryWrapper<ArVoucherReconcile>()
                .eq(ArVoucherReconcile::getBizType, type.name())
                .eq(ArVoucherReconcile::getBizId, bizId)
                .eq(ArVoucherReconcile::getRuleCode, result.code()));
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            ArVoucherReconcile row = new ArVoucherReconcile();
            row.setTenantId(TenantContext.getTenantId());
            row.setBizType(type.name());
            row.setBizId(bizId);
            row.setRuleCode(result.code());
            row.setRuleName(result.name());
            row.setExpectedValue(shorten(result.expected(), 256));
            row.setActualValue(shorten(result.actual(), 256));
            row.setStatus(result.status());
            row.setMessage(shorten(result.message(), 512));
            row.setCheckedAt(now);
            row.setHandledStatus(HANDLE_PENDING);
            reconcileMapper.insert(row);
            return row;
        }
        String previousStatus = existing.getStatus();
        existing.setRuleName(result.name());
        existing.setExpectedValue(shorten(result.expected(), 256));
        existing.setActualValue(shorten(result.actual(), 256));
        existing.setStatus(result.status());
        existing.setMessage(shorten(result.message(), 512));
        existing.setCheckedAt(now);
        // 结论切走 DIFF 时清掉旧处置痕迹，避免「上次已确认」掩盖这次的差异；
        // 切进 DIFF 时重置为待处理，要求本次重新处置。
        if (!DIFF.equals(result.status())) {
            existing.setHandledStatus(HANDLE_PENDING);
            existing.setHandledBy(null);
            existing.setHandledAt(null);
            existing.setHandleRemark(null);
        } else if (!DIFF.equals(previousStatus)) {
            existing.setHandledStatus(HANDLE_PENDING);
            existing.setHandledBy(null);
            existing.setHandledAt(null);
            existing.setHandleRemark(null);
        }
        reconcileMapper.updateById(existing);
        return existing;
    }

    private void updateVoucherStatus(BizType type, Long bizId, String status) {
        LocalDateTime now = LocalDateTime.now();
        if (type == BizType.STANDARD_VOUCHER) {
            standardVoucherMapper.update(null, new LambdaUpdateWrapper<ArStandardVoucher>()
                    .eq(ArStandardVoucher::getId, bizId)
                    .set(ArStandardVoucher::getReconcileStatus, status)
                    .set(ArStandardVoucher::getReconcileCheckedAt, now));
        } else {
            eInvoiceMapper.update(null, new LambdaUpdateWrapper<ArEInvoice>()
                    .eq(ArEInvoice::getId, bizId)
                    .set(ArEInvoice::getReconcileStatus, status)
                    .set(ArEInvoice::getReconcileCheckedAt, now));
        }
    }

    /** 汇总：只要还有未处置 DIFF 就是 DIFF；DIFF 全部处置完记 CONFIRMED；全 SKIP 记 SKIP；否则 MATCH。 */
    private static String overallOf(List<ArVoucherReconcile> rows) {
        boolean anyDiff = false;
        boolean anyPendingDiff = false;
        boolean anyPass = false;
        for (ArVoucherReconcile row : rows) {
            if (DIFF.equals(row.getStatus())) {
                anyDiff = true;
                if (HANDLE_PENDING.equals(row.getHandledStatus()) || row.getHandledStatus() == null) {
                    anyPendingDiff = true;
                }
            } else if (PASS.equals(row.getStatus())) {
                anyPass = true;
            }
        }
        if (anyPendingDiff) {
            return DIFF;
        }
        if (anyDiff) {
            return CONFIRMED;
        }
        if (anyPass) {
            return MATCH;
        }
        return rows.isEmpty() ? UNCHECKED : SKIP;
    }

    private static BigDecimal invoiceAmountOf(BigDecimal amount, BigDecimal taxAmount) {
        if (amount == null && taxAmount == null) {
            return null;
        }
        return (amount == null ? BigDecimal.ZERO : amount).add(taxAmount == null ? BigDecimal.ZERO : taxAmount);
    }

    private static String money(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    private static String date(LocalDate value) {
        return value == null ? null : value.toString();
    }


    private record RuleResult(String code, String name, String expected, String actual,
                              String status, String message) {
    }

    private static String shorten(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    /** 比对结果精简视图（供接口直接返回，避免前端拿一堆内部列）。 */
    public List<Map<String, Object>> view(BizType type, Long bizId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ArVoucherReconcile row : list(type, bizId)) {
            Map<String, Object> item = new java.util.LinkedHashMap<>();
            item.put("ruleCode", row.getRuleCode());
            item.put("ruleName", row.getRuleName());
            item.put("expectedValue", row.getExpectedValue());
            item.put("actualValue", row.getActualValue());
            item.put("status", row.getStatus());
            item.put("message", row.getMessage());
            item.put("checkedAt", row.getCheckedAt());
            item.put("handledStatus", row.getHandledStatus());
            item.put("handledAt", row.getHandledAt());
            item.put("handleRemark", row.getHandleRemark());
            out.add(item);
        }
        return out;
    }
}
