package com.fssc.archive.inbound.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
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
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 票面多因子查重（归档前重复票拦截）。
 *
 * <p>为什么不能只靠「唯一号幂等」：现有接收逻辑按 {@code (品类, 唯一号)} 幂等，
 * 命中时会把 {@code voucher_no} 静默改成新凭证号——同一张票被后推的凭证「抢走」，
 * 先推的那张凭证归档时票就不见了。查重要解决三件事：</p>
 * <ol>
 *   <li><b>发现</b>：同一票面出现在另一张凭证下 → 标 SUSPECT，不静默改归属。</li>
 *   <li><b>不误杀</b>：同一凭证的重复推送（幂等重推）不算重复。</li>
 *   <li><b>可处置</b>：人工确认「确实是两张不同的原始凭证」后置 CONFIRMED，归档放行。</li>
 * </ol>
 *
 * <p>按发票代码+号码查重并排除作废单。
 * 本实现按「品类+唯一号」与「代码+号码+价税合计+销方税号」两组因子，且区分凭证归属。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoucherDedupService {

    public static final String NORMAL = "NORMAL";
    public static final String SUSPECT = "SUSPECT";
    public static final String CONFIRMED = "CONFIRMED";

    private final ArStandardVoucherMapper standardVoucherMapper;
    private final ArEInvoiceMapper eInvoiceMapper;

    /** 查重结论。status=NORMAL 表示无冲突；hitId 指向已存在的那一行。 */
    public record DedupResult(String status, Long hitId, String message) {
        public boolean suspect() {
            return SUSPECT.equals(status);
        }

        static DedupResult normal() {
            return new DedupResult(NORMAL, null, null);
        }
    }

    /**
     * 标准凭证查重：同一品类下同一唯一号已挂在<b>另一张</b>凭证号下即判疑似重复。
     *
     * @param kind      凭证品类
     * @param uniqueNo  凭证唯一号（解析失败时为 FAILED-xxx，不参与判重）
     * @param voucherNo 本次推送要关联的凭证号（可空）
     * @param selfId    本次更新时的自身主键（新增传 null）
     */
    public DedupResult checkStandard(StandardVoucherKind kind, String uniqueNo, String voucherNo, Long selfId) {
        if (kind == null || isBlank(uniqueNo) || uniqueNo.startsWith("FAILED-")) {
            return DedupResult.normal();
        }
        LambdaQueryWrapper<ArStandardVoucher> query = new LambdaQueryWrapper<ArStandardVoucher>()
                .eq(ArStandardVoucher::getVoucherKind, kind.name())
                .eq(ArStandardVoucher::getVoucherUniqueNo, uniqueNo);
        if (selfId != null) {
            query.ne(ArStandardVoucher::getId, selfId);
        }
        List<ArStandardVoucher> candidates = standardVoucherMapper.selectList(query);
        for (ArStandardVoucher candidate : candidates) {
            String otherVoucherNo = candidate.getVoucherNo();
            if (!isBlank(voucherNo) && !isBlank(otherVoucherNo) && !voucherNo.trim().equals(otherVoucherNo.trim())) {
                return new DedupResult(SUSPECT, candidate.getId(),
                        "同一张" + kind.getLabel() + "（唯一号 " + uniqueNo + "）已关联凭证 "
                                + otherVoucherNo + "，本次推送要关联凭证 " + voucherNo
                                + "；疑似重复归档，需人工确认");
            }
        }
        return DedupResult.normal();
    }

    /**
     * 数电票查重：代码 + 号码 + 价税合计 + 销方税号 四因子全等，且已挂在另一张凭证下。
     */
    public DedupResult checkEInvoice(String invoiceCode, String invoiceNo, java.math.BigDecimal amountInclTax,
                                     String sellerTaxNo, String voucherNo, Long selfId) {
        if (isBlank(invoiceNo)) {
            return DedupResult.normal();
        }
        LambdaQueryWrapper<ArEInvoice> query = new LambdaQueryWrapper<ArEInvoice>()
                .eq(ArEInvoice::getInvoiceNo, invoiceNo.trim());
        if (!isBlank(invoiceCode)) {
            query.eq(ArEInvoice::getInvoiceCode, invoiceCode.trim());
        }
        if (amountInclTax != null) {
            query.eq(ArEInvoice::getAmountInclTax, amountInclTax);
        }
        if (!isBlank(sellerTaxNo)) {
            query.eq(ArEInvoice::getSellerTaxNo, sellerTaxNo.trim());
        }
        if (selfId != null) {
            query.ne(ArEInvoice::getId, selfId);
        }
        List<ArEInvoice> candidates = eInvoiceMapper.selectList(query);
        for (ArEInvoice candidate : candidates) {
            String otherVoucherNo = candidate.getVoucherNo();
            if (!isBlank(voucherNo) && !isBlank(otherVoucherNo) && !voucherNo.trim().equals(otherVoucherNo.trim())) {
                return new DedupResult(SUSPECT, candidate.getId(),
                        "同一张数电票（" + invoiceNo + "，价税合计 " + amountInclTax + "）已关联凭证 "
                                + otherVoucherNo + "，本次推送要关联凭证 " + voucherNo
                                + "；疑似重复归档，需人工确认");
            }
        }
        return DedupResult.normal();
    }

    /**
     * 归档闸：所涉凭证存在未处置的疑似重复票时阻断，并把冲突票号与对方凭证号一并报出。
     *
     * @param archiveNo  案卷号（仅用于报错文案）
     * @param voucherIds 卷内关联的凭证 ID（可空）
     * @param voucherNos 卷内关联的凭证号（可空）
     */
    public void assertArchivable(String archiveNo, Collection<Long> voucherIds, Collection<String> voucherNos) {
        List<String> conflicts = findConflicts(voucherIds, voucherNos);
        if (!conflicts.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "案卷 " + archiveNo + " 归档前置未满足：存在疑似重复归档的电子凭证，需先在「电子凭证台账」确认或作废。冲突："
                            + String.join("；", conflicts));
        }
    }

    /** 列出与给定凭证相关的疑似重复票（供页面预警与归档闸共用）。 */
    public List<String> findConflicts(Collection<Long> voucherIds, Collection<String> voucherNos) {
        List<String> conflicts = new ArrayList<>();
        Set<Long> ids = nonNullIds(voucherIds);
        Set<String> nos = nonBlank(voucherNos);

        if (!ids.isEmpty() || !nos.isEmpty()) {
            LambdaQueryWrapper<ArStandardVoucher> standard = new LambdaQueryWrapper<ArStandardVoucher>()
                    .eq(ArStandardVoucher::getDedupStatus, SUSPECT)
                    .and(wrapper -> {
                        boolean first = true;
                        if (!ids.isEmpty()) {
                            wrapper.in(ArStandardVoucher::getVoucherId, ids);
                            first = false;
                        }
                        if (!nos.isEmpty()) {
                            if (!first) {
                                wrapper.or();
                            }
                            wrapper.in(ArStandardVoucher::getVoucherNo, nos);
                        }
                    });
            for (ArStandardVoucher row : standardVoucherMapper.selectList(standard)) {
                conflicts.add(describeStandard(row));
            }

            LambdaQueryWrapper<ArEInvoice> invoice = new LambdaQueryWrapper<ArEInvoice>()
                    .eq(ArEInvoice::getDedupStatus, SUSPECT)
                    .and(wrapper -> {
                        boolean first = true;
                        if (!ids.isEmpty()) {
                            wrapper.in(ArEInvoice::getVoucherId, ids);
                            first = false;
                        }
                        if (!nos.isEmpty()) {
                            if (!first) {
                                wrapper.or();
                            }
                            wrapper.in(ArEInvoice::getVoucherNo, nos);
                        }
                    });
            for (ArEInvoice row : eInvoiceMapper.selectList(invoice)) {
                conflicts.add(describeInvoice(row));
            }
        }
        return conflicts;
    }

    /** 人工确认「非重复」，归档放行；留处置人与说明。 */
    @Transactional(rollbackFor = Exception.class)
    public void confirmStandard(Long id, String remark) {
        ArStandardVoucher row = requireStandard(id);
        standardVoucherMapper.update(null, new LambdaUpdateWrapper<ArStandardVoucher>()
                .eq(ArStandardVoucher::getId, id)
                .set(ArStandardVoucher::getDedupStatus, CONFIRMED)
                .set(ArStandardVoucher::getDedupMessage, appendRemark(row.getDedupMessage(), remark))
                .set(ArStandardVoucher::getDedupCheckedAt, LocalDateTime.now()));
        log.info("[查重] 标准凭证 {} 人工确认非重复（{}）", id, remark);
    }

    /** 人工确认「非重复」（数电票）。 */
    @Transactional(rollbackFor = Exception.class)
    public void confirmInvoice(Long id, String remark) {
        ArEInvoice row = eInvoiceMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "数电票不存在：" + id);
        }
        eInvoiceMapper.update(null, new LambdaUpdateWrapper<ArEInvoice>()
                .eq(ArEInvoice::getId, id)
                .set(ArEInvoice::getDedupStatus, CONFIRMED)
                .set(ArEInvoice::getDedupMessage, appendRemark(row.getDedupMessage(), remark))
                .set(ArEInvoice::getDedupCheckedAt, LocalDateTime.now()));
        log.info("[查重] 数电票 {} 人工确认非重复（{}）", id, remark);
    }

    /** 把查重结论写回标准凭证（新增/重推时调用）。 */
    @Transactional(rollbackFor = Exception.class)
    public void applyStandard(Long id, DedupResult result) {
        standardVoucherMapper.update(null, new LambdaUpdateWrapper<ArStandardVoucher>()
                .eq(ArStandardVoucher::getId, id)
                .set(ArStandardVoucher::getDedupStatus, result.status())
                .set(ArStandardVoucher::getDedupHitId, result.hitId())
                .set(ArStandardVoucher::getDedupMessage, result.message())
                .set(ArStandardVoucher::getDedupCheckedAt, LocalDateTime.now()));
    }

    /** 把查重结论写回数电票。 */
    @Transactional(rollbackFor = Exception.class)
    public void applyInvoice(Long id, DedupResult result) {
        int updated = eInvoiceMapper.update(null, new LambdaUpdateWrapper<ArEInvoice>()
                .eq(ArEInvoice::getId, id)
                .set(ArEInvoice::getDedupStatus, result.status())
                .set(ArEInvoice::getDedupHitId, result.hitId())
                .set(ArEInvoice::getDedupMessage, result.message())
                .set(ArEInvoice::getDedupCheckedAt, LocalDateTime.now()));
        if (updated == 0) {
            log.warn("[查重] 数电票 {} 查重结论写回未命中行", id);
        }
    }

    /** 疑似重复队列（管理端）。 */
    public List<ArStandardVoucher> listSuspectStandards() {
        return standardVoucherMapper.selectList(new LambdaQueryWrapper<ArStandardVoucher>()
                .eq(ArStandardVoucher::getDedupStatus, SUSPECT)
                .orderByDesc(ArStandardVoucher::getDedupCheckedAt)
                .last("LIMIT 200"));
    }

    private ArStandardVoucher requireStandard(Long id) {
        ArStandardVoucher row = standardVoucherMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "电子凭证不存在：" + id);
        }
        return row;
    }

    private static String describeStandard(ArStandardVoucher row) {
        return firstNonBlank(row.getVoucherUniqueNo(), "凭证#" + row.getId())
                + "（挂于凭证 " + firstNonBlank(row.getVoucherNo(), "未关联") + "）";
    }

    private static String describeInvoice(ArEInvoice row) {
        return "数电票 " + firstNonBlank(row.getInvoiceNo(), "#" + row.getId())
                + "（挂于凭证 " + firstNonBlank(row.getVoucherNo(), "未关联") + "）";
    }

    private static String appendRemark(String message, String remark) {
        String base = message == null ? "" : message;
        String suffix = isBlank(remark) ? "（人工确认非重复）" : "（人工确认非重复：" + remark.trim() + "）";
        String merged = base + suffix;
        return merged.length() <= 512 ? merged : merged.substring(0, 512);
    }

    private static Set<Long> nonNullIds(Collection<Long> values) {
        Set<Long> out = new LinkedHashSet<>();
        if (values != null) {
            for (Long value : values) {
                if (value != null) {
                    out.add(value);
                }
            }
        }
        return out;
    }

    private static Set<String> nonBlank(Collection<String> values) {
        Set<String> out = new LinkedHashSet<>();
        if (values != null) {
            for (String value : values) {
                if (!isBlank(value)) {
                    out.add(value.trim());
                }
            }
        }
        return out;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value;
            }
        }
        return null;
    }
}
