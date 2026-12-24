package com.fssc.archive.inbound.service;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArVoucherChangeLog;
import com.fssc.archive.inbound.mapper.ArVoucherChangeLogMapper;

import lombok.extern.slf4j.Slf4j;

/**
 * 票面字段级变更留痕。
 *
 * <p>三条纪律：</p>
 * <ol>
 *   <li><b>只记变化</b>：值没变的字段不落行，避免把「重推一次」写成几百条噪音。</li>
 *   <li><b>串链</b>：同一张凭证内 seq 连续，row_hash = H(prev_hash + 规范化内容)，
 *       删行/改行必断链，与操作审计链（{@code ar_audit_log_chain}）同一把尺。</li>
 *   <li><b>人工修正必须有原因</b>：没有原因的改票面等于没有责任人，拒绝写入。</li>
 * </ol>
 */
@Slf4j
@Service
public class VoucherChangeLogService {

    /** 链首前序哈希（64 个 0，与审计链一致）。 */
    private static final String ZERO_HASH = "0".repeat(64);
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");
    private static final int MAX_RETRY = 3;

    /** 变更留痕覆盖的业务类型。 */
    public enum BizType {
        STANDARD_VOUCHER, EINVOICE
    }

    /** 一个字段的变化。 */
    public record FieldChange(String field, String label, String oldValue, String newValue) {
    }

    /** 字段定义：属性名 + 中文名（顺序即前端展示顺序）。 */
    public record FieldDef(String name, String label) {
    }

    private static final List<FieldDef> STANDARD_FIELDS = List.of(
            new FieldDef("voucherKind", "凭证品类"),
            new FieldDef("voucherUniqueNo", "凭证唯一号"),
            new FieldDef("voucherNo", "会计凭证号"),
            new FieldDef("issueDate", "凭证日期"),
            new FieldDef("amount", "金额"),
            new FieldDef("taxAmount", "税额"),
            new FieldDef("currency", "币种"),
            new FieldDef("sellerName", "销方 / 收款方"),
            new FieldDef("sellerTin", "销方税号"),
            new FieldDef("buyerName", "购方 / 付款方"),
            new FieldDef("buyerTin", "购方税号"),
            new FieldDef("parseStatus", "解析状态"),
            new FieldDef("contentHash", "内容摘要"));

    private static final List<FieldDef> EINVOICE_FIELDS = List.of(
            new FieldDef("invoiceCode", "发票代码"),
            new FieldDef("invoiceNo", "发票号码"),
            new FieldDef("invoiceDate", "开票日期"),
            new FieldDef("invoiceType", "发票类型"),
            new FieldDef("sellerName", "销方名称"),
            new FieldDef("sellerTaxNo", "销方税号"),
            new FieldDef("buyerName", "购方名称"),
            new FieldDef("buyerTaxNo", "购方税号"),
            new FieldDef("amountExclTax", "不含税金额"),
            new FieldDef("taxAmount", "税额"),
            new FieldDef("amountInclTax", "价税合计"),
            new FieldDef("totalAmount", "合计金额"),
            new FieldDef("checkCode", "校验码"),
            new FieldDef("voucherNo", "会计凭证号"),
            new FieldDef("parseStatus", "解析状态"),
            new FieldDef("contentHash", "内容摘要"));

    private final ArVoucherChangeLogMapper mapper;
    private final ArchiveCryptoService crypto;

    public VoucherChangeLogService(ArVoucherChangeLogMapper mapper, ArchiveCryptoService crypto) {
        this.mapper = mapper;
        this.crypto = crypto;
    }

    /** 标准凭证字段快照（属性名 → 字符串值）。 */
    public Map<String, String> snapshotStandard(Object entity) {
        return snapshot(entity, STANDARD_FIELDS);
    }

    /** 数电票字段快照。 */
    public Map<String, String> snapshotEInvoice(Object entity) {
        return snapshot(entity, EINVOICE_FIELDS);
    }

    /** 比较两份快照，返回发生变化的字段（含中文名）。 */
    public List<FieldChange> diff(Map<String, String> before, Map<String, String> after,
                                  List<FieldDef> fields) {
        List<FieldChange> out = new ArrayList<>();
        for (FieldDef def : fields) {
            String oldValue = before == null ? null : before.get(def.name());
            String newValue = after == null ? null : after.get(def.name());
            if (!Objects.equals(oldValue, newValue)) {
                out.add(new FieldChange(def.name(), def.label(), oldValue, newValue));
            }
        }
        return out;
    }

    /** 按业务类型取字段定义（供上层 diff 复用）。 */
    public List<FieldDef> fieldsOf(BizType type) {
        return type == BizType.STANDARD_VOUCHER ? STANDARD_FIELDS : EINVOICE_FIELDS;
    }

    /**
     * 记录一批字段变更，返回写入行数。
     *
     * <p>并发下唯一键（tenant+biz+seq）会挡住重复序号，重试时重算链尾即可；
     * 重试上限 3 次，仍冲突则抛业务异常交由上层事务回滚（不允许静默丢日志）。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public int record(BizType type, Long bizId, List<FieldChange> changes, String reason) {
        if (changes == null || changes.isEmpty()) {
            return 0;
        }
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BizException(ErrorCode.TENANT_CONTEXT_MISSING, "票面变更留痕缺少租户上下文");
        }
        String normalizedReason = reason == null ? null : reason.trim();
        if (normalizedReason != null && normalizedReason.isEmpty()) {
            normalizedReason = null;
        }
        String algorithm = crypto.writesSm3() ? ArchiveCryptoService.SM3 : ArchiveCryptoService.SHA256;
        LoginUser user = UserContext.get();
        Long userId = user == null ? null : user.getUserId();
        String userName = user == null ? "SYSTEM" : firstNonBlank(user.getRealName(), user.getUsername(), "SYSTEM");
        LocalDateTime now = micros(LocalDateTime.now());

        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            ArVoucherChangeLog tail = mapper.selectChainTail(tenantId, type.name(), bizId);
            long sequence = tail == null ? 0L : tail.getChangeSeq();
            String previousHash = tail == null ? ZERO_HASH : tail.getRowHash();
            try {
                int written = 0;
                for (FieldChange change : changes) {
                    sequence++;
                    ArVoucherChangeLog row = new ArVoucherChangeLog();
                    row.setTenantId(tenantId);
                    row.setBizType(type.name());
                    row.setBizId(bizId);
                    row.setChangeSeq(sequence);
                    row.setFieldName(trim(change.field(), 64));
                    row.setFieldLabel(trim(change.label(), 64));
                    row.setOldValue(trim(change.oldValue(), 1024));
                    row.setNewValue(trim(change.newValue(), 1024));
                    row.setChangeReason(trim(normalizedReason, 256));
                    row.setChangedBy(userId);
                    row.setChangedByName(trim(userName, 64));
                    row.setChangedAt(now);
                    row.setHashAlgorithm(algorithm);
                    row.setPrevHash(previousHash);
                    row.setRowHash(hash(previousHash, canonical(row), algorithm));
                    mapper.insert(row);
                    previousHash = row.getRowHash();
                    written++;
                }
                log.info("[票面留痕] {}#{} 记录 {} 个字段变更（原因：{}）",
                        type, bizId, written, normalizedReason == null ? "系统变更" : normalizedReason);
                return written;
            } catch (DuplicateKeyException conflict) {
                if (attempt == MAX_RETRY) {
                    throw conflict;
                }
                log.warn("[票面留痕] {}#{} 链序号并发冲突，第 {} 次重试", type, bizId, attempt);
            }
        }
        return 0;
    }

    /** 某张凭证的变更历史（按 seq 升序）。 */
    public List<ArVoucherChangeLog> list(BizType type, Long bizId) {
        return mapper.selectList(new LambdaQueryWrapper<ArVoucherChangeLog>()
                .eq(ArVoucherChangeLog::getBizType, type.name())
                .eq(ArVoucherChangeLog::getBizId, bizId)
                .orderByAsc(ArVoucherChangeLog::getChangeSeq));
    }

    /**
     * 校验一张凭证的变更链是否完整：seq 连续、前序哈希衔接、行哈希可重算。
     *
     * @return valid=true 表示没有被删改；issues 列出断点
     */
    public Map<String, Object> verify(BizType type, Long bizId) {
        List<ArVoucherChangeLog> rows = list(type, bizId);
        List<String> issues = new ArrayList<>();
        String previousHash = ZERO_HASH;
        long expected = 1L;
        for (ArVoucherChangeLog row : rows) {
            String location = "序号 " + row.getChangeSeq();
            if (row.getChangeSeq() == null || row.getChangeSeq() != expected) {
                issues.add(location + "：链序号不连续");
            }
            if (!previousHash.equals(row.getPrevHash())) {
                issues.add(location + "：前序哈希不匹配");
            }
            String algorithm = row.getHashAlgorithm() == null ? ArchiveCryptoService.SHA256 : row.getHashAlgorithm();
            String calculated = hash(previousHash, canonical(row), algorithm);
            if (!calculated.equals(row.getRowHash())) {
                issues.add(location + "：行哈希不匹配（内容被改过）");
            }
            previousHash = row.getRowHash();
            expected++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("valid", issues.isEmpty());
        result.put("checkedRows", rows.size());
        result.put("lastSeq", rows.isEmpty() ? 0 : rows.get(rows.size() - 1).getChangeSeq());
        result.put("lastHash", previousHash);
        result.put("issues", issues);
        return result;
    }

    private Map<String, String> snapshot(Object entity, List<FieldDef> fields) {
        Map<String, String> values = new LinkedHashMap<>();
        if (entity == null) {
            return values;
        }
        for (FieldDef def : fields) {
            values.put(def.name(), read(entity, def.name()));
        }
        return values;
    }

    /** 反射读 getter，BigDecimal 用 toPlainString（100.00 与 100.0 视为同一个值）。 */
    private static String read(Object entity, String property) {
        String getter = "get" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
        try {
            Method method = entity.getClass().getMethod(getter);
            Object value = method.invoke(entity);
            if (value == null) {
                return null;
            }
            if (value instanceof BigDecimal decimal) {
                return decimal.toPlainString();
            }
            if (value instanceof LocalDate date) {
                return date.toString();
            }
            if (value instanceof LocalDateTime dateTime) {
                return TIME_FORMAT.format(dateTime);
            }
            return value.toString();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("票面留痕读取字段失败：" + property, error);
        }
    }

    /**
     * 规范化内容：长度前缀拼接，避免 "a,b" 与 "a" + "b" 撞哈希。
     *
     * <p>刻意不包含 prev_hash（它单独拼在哈希输入最前面），也不包含 row_hash 自身。</p>
     */
    private static String canonical(ArVoucherChangeLog row) {
        StringBuilder out = new StringBuilder();
        append(out, row.getTenantId());
        append(out, row.getBizType());
        append(out, row.getBizId());
        append(out, row.getChangeSeq());
        append(out, row.getFieldName());
        append(out, row.getFieldLabel());
        append(out, row.getOldValue());
        append(out, row.getNewValue());
        append(out, row.getChangeReason());
        append(out, row.getChangedBy());
        append(out, row.getChangedByName());
        append(out, row.getChangedAt() == null ? null : TIME_FORMAT.format(row.getChangedAt()));
        if (ArchiveCryptoService.SM3.equals(row.getHashAlgorithm())) {
            append(out, ArchiveCryptoService.SM3);
        }
        return out.toString();
    }

    private String hash(String previousHash, String payload, String algorithm) {
        byte[] input = (previousHash + "\0" + payload).getBytes(StandardCharsets.UTF_8);
        return crypto.digestHex(algorithm, input);
    }

    private static void append(StringBuilder out, Object value) {
        if (value == null) {
            out.append("-1:");
            return;
        }
        String text = value.toString();
        out.append(text.length()).append(':').append(text);
    }

    private static LocalDateTime micros(LocalDateTime value) {
        return value.withNano((value.getNano() / 1000) * 1000);
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
