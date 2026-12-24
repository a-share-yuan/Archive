package com.fssc.archive.inbound.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.entity.ArVoucherChangeLog;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.inbound.service.VoucherChangeLogService.BizType;
import com.fssc.archive.inbound.service.VoucherChangeLogService.FieldChange;
import com.fssc.archive.inbound.service.VoucherDedupService.DedupResult;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 电子凭证治理编排：人工修正（留痕）+ 重查重 + 重比对 + 归档闸。
 *
 * <p>把三件事收在一个入口，避免「改了票面忘了重新查重」「确认了差异忘了刷新状态」。
 * 修正接口只允许改票面要素，唯一号与原始 XML 不可改——那是凭证身份与证据本体。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoucherGovernanceService {

    /** 标准凭证允许人工修正的字段。 */
    private static final Set<String> STANDARD_EDITABLE = Set.of(
            "voucherNo", "issueDate", "amount", "taxAmount", "currency",
            "sellerName", "sellerTin", "buyerName", "buyerTin");

    /** 数电票允许人工修正的字段。 */
    private static final Set<String> EINVOICE_EDITABLE = Set.of(
            "voucherNo", "invoiceDate", "amountExclTax", "taxAmount", "amountInclTax", "totalAmount",
            "checkCode", "sellerName", "sellerTaxNo", "buyerName", "buyerTaxNo");

    private final ArStandardVoucherMapper standardVoucherMapper;
    private final ArEInvoiceMapper eInvoiceMapper;
    private final VoucherChangeLogService changeLogService;
    private final VoucherDedupService dedupService;
    private final VoucherReconcileService reconcileService;

    /**
     * 人工修正票面要素并留痕，随后自动重跑查重与比对。
     *
     * @param fields 待修改字段（属性名 → 新值），值可为字符串/数字/日期字符串
     * @param reason 修正原因，必填（没有责任人的改票不接受）
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> correct(BizType type, Long id, Map<String, Object> fields, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "修正票面必须填写原因");
        }
        if (fields == null || fields.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "未提交任何待修正字段");
        }
        Set<String> editable = type == BizType.STANDARD_VOUCHER ? STANDARD_EDITABLE : EINVOICE_EDITABLE;
        List<String> rejected = new ArrayList<>();
        for (String field : fields.keySet()) {
            if (!editable.contains(field)) {
                rejected.add(field);
            }
        }
        if (!rejected.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "以下字段不允许人工修正（凭证身份与证据本体）：" + String.join("、", rejected));
        }

        if (type == BizType.STANDARD_VOUCHER) {
            return correctStandard(id, fields, reason);
        }
        return correctInvoice(id, fields, reason);
    }

    /** 变更历史 + 链校验。 */
    public Map<String, Object> changes(BizType type, Long id) {
        List<ArVoucherChangeLog> rows = changeLogService.list(type, id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("list", rows);
        out.put("chain", changeLogService.verify(type, id));
        return out;
    }

    /** 重跑查重（人工触发）。 */
    @Transactional(rollbackFor = Exception.class)
    public DedupResult recheckDedup(BizType type, Long id) {
        if (type == BizType.STANDARD_VOUCHER) {
            ArStandardVoucher row = standardVoucherMapper.selectById(id);
            if (row == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "电子凭证不存在：" + id);
            }
            StandardVoucherKind kind = StandardVoucherKind.fromCode(row.getVoucherKind());
            DedupResult result = dedupService.checkStandard(kind, row.getVoucherUniqueNo(), row.getVoucherNo(), id);
            dedupService.applyStandard(id, result);
            return result;
        }
        ArEInvoice row = eInvoiceMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "数电票不存在：" + id);
        }
        DedupResult result = dedupService.checkEInvoice(row.getInvoiceCode(), row.getInvoiceNo(),
                row.getAmountInclTax(), row.getSellerTaxNo(), row.getVoucherNo(), id);
        dedupService.applyInvoice(id, result);
        return result;
    }

    /** 归档闸：疑似重复票 + 未处置的票面/入账差异，任一命中即拦。 */
    public void assertArchivable(String archiveNo, java.util.Collection<Long> voucherIds,
                                 java.util.Collection<String> voucherNos) {
        List<String> issues = findGateIssues(voucherIds, voucherNos);
        if (!issues.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "案卷 " + archiveNo + " 归档前置未满足：" + String.join("；", issues));
        }
    }

    /**
     * 归档闸的非抛出版本：给批量归档用（逐单跳过并汇总原因，不整批报错）。
     *
     * @return 空列表表示可归档
     */
    public List<String> findGateIssues(java.util.Collection<Long> voucherIds,
                                       java.util.Collection<String> voucherNos) {
        List<String> issues = new ArrayList<>(dedupService.findConflicts(voucherIds, voucherNos));
        issues.addAll(reconcileService.findConflicts(voucherIds, voucherNos));
        return issues;
    }

    private Map<String, Object> correctStandard(Long id, Map<String, Object> fields, String reason) {
        ArStandardVoucher row = standardVoucherMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "电子凭证不存在：" + id);
        }
        Map<String, String> before = changeLogService.snapshotStandard(row);
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            applyStandardField(row, entry.getKey(), entry.getValue());
        }
        Map<String, String> after = changeLogService.snapshotStandard(row);
        List<FieldChange> changes = changeLogService.diff(before, after,
                changeLogService.fieldsOf(BizType.STANDARD_VOUCHER));
        if (changes.isEmpty()) {
            return result("NO_CHANGE", 0, null, null);
        }
        standardVoucherMapper.updateById(row);
        changeLogService.record(BizType.STANDARD_VOUCHER, id, changes, reason);
        // 改完票面要重新判重（可能改成了与另一张票同号）与重新比对（金额可能变了）
        StandardVoucherKind kind = StandardVoucherKind.fromCode(row.getVoucherKind());
        DedupResult dedup = dedupService.checkStandard(kind, row.getVoucherUniqueNo(), row.getVoucherNo(), id);
        dedupService.applyStandard(id, dedup);
        VoucherReconcileService.Outcome outcome = reconcileService.run(BizType.STANDARD_VOUCHER, id);
        log.info("[票面修正] STANDARD_VOUCHER#{} 修正 {} 个字段，查重={}，比对={}",
                id, changes.size(), dedup.status(), outcome.status());
        return result("CORRECTED", changes.size(), dedup, outcome.status());
    }

    private Map<String, Object> correctInvoice(Long id, Map<String, Object> fields, String reason) {
        ArEInvoice row = eInvoiceMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "数电票不存在：" + id);
        }
        Map<String, String> before = changeLogService.snapshotEInvoice(row);
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            applyInvoiceField(row, entry.getKey(), entry.getValue());
        }
        Map<String, String> after = changeLogService.snapshotEInvoice(row);
        List<FieldChange> changes = changeLogService.diff(before, after,
                changeLogService.fieldsOf(BizType.EINVOICE));
        if (changes.isEmpty()) {
            return result("NO_CHANGE", 0, null, null);
        }
        eInvoiceMapper.updateById(row);
        changeLogService.record(BizType.EINVOICE, id, changes, reason);
        DedupResult dedup = dedupService.checkEInvoice(row.getInvoiceCode(), row.getInvoiceNo(),
                row.getAmountInclTax(), row.getSellerTaxNo(), row.getVoucherNo(), id);
        dedupService.applyInvoice(id, dedup);
        VoucherReconcileService.Outcome outcome = reconcileService.run(BizType.EINVOICE, id);
        log.info("[票面修正] EINVOICE#{} 修正 {} 个字段，查重={}，比对={}",
                id, changes.size(), dedup.status(), outcome.status());
        return result("CORRECTED", changes.size(), dedup, outcome.status());
    }

    private static Map<String, Object> result(String status, Integer changedFields,
                                              DedupResult dedup, String reconcileStatus) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", status);
        out.put("changedFields", changedFields == null ? 0 : changedFields);
        if (dedup != null) {
            out.put("dedupStatus", dedup.status());
            out.put("dedupMessage", dedup.message());
        }
        if (reconcileStatus != null) {
            out.put("reconcileStatus", reconcileStatus);
        }
        return out;
    }

    private static void applyStandardField(ArStandardVoucher row, String field, Object value) {
        switch (field) {
            case "voucherNo" -> row.setVoucherNo(asString(value));
            case "issueDate" -> row.setIssueDate(asDate(value));
            case "amount" -> row.setAmount(asDecimal(value));
            case "taxAmount" -> row.setTaxAmount(asDecimal(value));
            case "currency" -> row.setCurrency(asString(value));
            case "sellerName" -> row.setSellerName(asString(value));
            case "sellerTin" -> row.setSellerTin(asString(value));
            case "buyerName" -> row.setBuyerName(asString(value));
            case "buyerTin" -> row.setBuyerTin(asString(value));
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "不支持的字段：" + field);
        }
    }

    private static void applyInvoiceField(ArEInvoice row, String field, Object value) {
        switch (field) {
            case "voucherNo" -> row.setVoucherNo(asString(value));
            case "invoiceDate" -> row.setInvoiceDate(asDate(value));
            case "amountExclTax" -> row.setAmountExclTax(asDecimal(value));
            case "taxAmount" -> row.setTaxAmount(asDecimal(value));
            case "amountInclTax" -> row.setAmountInclTax(asDecimal(value));
            case "totalAmount" -> row.setTotalAmount(asDecimal(value));
            case "checkCode" -> row.setCheckCode(asString(value));
            case "sellerName" -> row.setSellerName(asString(value));
            case "sellerTaxNo" -> row.setSellerTaxNo(asString(value));
            case "buyerName" -> row.setBuyerName(asString(value));
            case "buyerTaxNo" -> row.setBuyerTaxNo(asString(value));
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "不支持的字段：" + field);
        }
    }

    private static String asString(Object value) {
        if (value == null) {
            return null;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }

    private static BigDecimal asDecimal(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.toString().trim());
        } catch (NumberFormatException error) {
            throw new BizException(ErrorCode.PARAM_INVALID, "金额格式不合法：" + value);
        }
    }

    private static LocalDate asDate(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.toString().trim());
        } catch (RuntimeException error) {
            throw new BizException(ErrorCode.PARAM_INVALID, "日期格式应为 yyyy-MM-dd：" + value);
        }
    }

    /** 疑似重复队列（标准凭证侧）。 */
    public Map<String, Object> suspectQueue() {
        List<ArStandardVoucher> rows = dedupService.listSuspectStandards();
        List<Map<String, Object>> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ArStandardVoucher row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.getId());
            item.put("voucherKind", row.getVoucherKind());
            item.put("voucherUniqueNo", row.getVoucherUniqueNo());
            item.put("voucherNo", row.getVoucherNo());
            item.put("amount", row.getAmount());
            item.put("taxAmount", row.getTaxAmount());
            item.put("sellerName", row.getSellerName());
            item.put("dedupHitId", row.getDedupHitId());
            item.put("dedupMessage", row.getDedupMessage());
            item.put("dedupCheckedAt", row.getDedupCheckedAt());
            item.put("reconcileStatus", row.getReconcileStatus());
            items.add(item);
            seen.add(row.getVoucherNo());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", items.size());
        out.put("vouchers", seen);
        out.put("list", items);
        return out;
    }
}
