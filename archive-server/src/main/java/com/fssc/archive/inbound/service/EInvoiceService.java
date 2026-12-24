package com.fssc.archive.inbound.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 数电票结构化归档服务。
 *
 * <p>接收外部系统推送的 XML，解析要素落库（幂等：同租户+发票号唯一），
 * 并与凭证/档案建立关联，供凭证穿透页展示机读要素。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EInvoiceService {

    private final ArEInvoiceMapper mapper;
    private final EInvoiceXmlParser parser;
    private final VoucherChangeLogService changeLogService;
    private final VoucherDedupService dedupService;
    private final VoucherReconcileService reconcileService;

    /**
     * 接收并归档一张数电票 XML（幂等）。
     *
     * @param xml            XML 文本
     * @param sourceFileId   来源文件 ID
     * @param voucherNo      关联凭证号（可空）
     * @param submissionId   来源提交单（可空）
     * @param channelCode    入站通道编码
     * @return 落库后的结构化要素
     */
    @Transactional(rollbackFor = Exception.class)
    public ArEInvoice receive(String xml, String sourceFileId, String voucherNo,
                              Long submissionId, String channelCode) {
        ArEInvoice parsed = parser.parse(xml, sourceFileId);
        parsed.setVoucherNo(voucherNo);
        parsed.setSubmissionId(submissionId);
        parsed.setChannelCode(channelCode);
        parsed.setCreatedBy(UserContext.get() == null ? null : UserContext.get().getUserId());
        parsed.setCreatedAt(LocalDateTime.now());

        if (parsed.getParseStatus() == null || !"PARSED".equals(parsed.getParseStatus())
                || parsed.getInvoiceNo() == null || parsed.getInvoiceNo().isBlank()) {
            // 解析失败也要留痕，但用时间戳编号避免唯一键冲突
            parsed.setInvoiceNo("FAILED-" + System.currentTimeMillis());
        }

        Long tenantId = TenantContext.getTenantId();
        ArEInvoice exist = ArchiveDatabaseDialect.selectFirst(mapper, new LambdaQueryWrapper<ArEInvoice>()
                .eq(ArEInvoice::getTenantId, tenantId)
                .eq(ArEInvoice::getInvoiceNo, parsed.getInvoiceNo()));
        if (exist != null) {
            return reapply(exist, parsed, voucherNo, submissionId, channelCode);
        }
        mapper.insert(parsed);
        VoucherDedupService.DedupResult dedup = dedupService.checkEInvoice(parsed.getInvoiceCode(),
                parsed.getInvoiceNo(), parsed.getAmountInclTax(), parsed.getSellerTaxNo(),
                parsed.getVoucherNo(), parsed.getId());
        dedupService.applyInvoice(parsed.getId(), dedup);
        reconcileService.run(VoucherChangeLogService.BizType.EINVOICE, parsed.getId());
        log.info("[数电票] 归档成功 invoiceNo={} id={} voucherNo={} status={} dedup={}",
                parsed.getInvoiceNo(), parsed.getId(), voucherNo, parsed.getParseStatus(), dedup.status());
        return parsed;
    }

    /**
     * 幂等重推：更新关联信息，不重复建记录。
     *
     * <p>与标准凭证同一把尺：同一张票已挂凭证 A、本次要挂凭证 B 时不抢归属，
     * 只标 SUSPECT；要素被改写时逐字段留痕（含内容摘要）。</p>
     */
    private ArEInvoice reapply(ArEInvoice exist, ArEInvoice incoming, String voucherNo,
                               Long submissionId, String channelCode) {
        Map<String, String> before = changeLogService.snapshotEInvoice(exist);
        String requested = blankToNull(voucherNo);
        String current = blankToNull(exist.getVoucherNo());
        VoucherDedupService.DedupResult dedup = dedupService.checkEInvoice(exist.getInvoiceCode(),
                exist.getInvoiceNo(), exist.getAmountInclTax(), exist.getSellerTaxNo(), requested, exist.getId());
        boolean ownershipConflict = dedup.suspect()
                && requested != null && current != null && !requested.equals(current);
        if (requested != null && !ownershipConflict) {
            exist.setVoucherNo(requested);
        } else if (ownershipConflict) {
            log.warn("[数电票] 疑似重复归档：{} 已挂凭证 {}，本次要求挂 {}，保持原归属待人工确认",
                    exist.getInvoiceNo(), current, requested);
        }
        if (submissionId != null) {
            exist.setSubmissionId(submissionId);
        }
        if (!java.util.Objects.equals(exist.getRawXml(), incoming.getRawXml())) {
            exist.setRawXml(incoming.getRawXml());
            exist.setContentHash(incoming.getContentHash());
        }
        exist.setParseStatus(incoming.getParseStatus());
        exist.setParseMessage(incoming.getParseMessage());
        exist.setUpdateTime(LocalDateTime.now());

        List<VoucherChangeLogService.FieldChange> changes = changeLogService.diff(before,
                changeLogService.snapshotEInvoice(exist),
                changeLogService.fieldsOf(VoucherChangeLogService.BizType.EINVOICE));
        if (!changes.isEmpty()) {
            mapper.updateById(exist);
            changeLogService.record(VoucherChangeLogService.BizType.EINVOICE, exist.getId(), changes,
                    "数电票重推改写（渠道 " + (channelCode == null ? "" : channelCode) + "）");
        }
        dedupService.applyInvoice(exist.getId(), dedup);
        reconcileService.run(VoucherChangeLogService.BizType.EINVOICE, exist.getId());
        log.info("[数电票] 幂等重推 invoiceNo={} id={} 改写字段={} dedup={}",
                exist.getInvoiceNo(), exist.getId(), changes.size(), dedup.status());
        return exist;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }

    /** 按凭证号查数电票要素（凭证穿透展示用）。 */
    public List<ArEInvoice> listByVoucherNo(String voucherNo) {
        if (voucherNo == null || voucherNo.isBlank()) {
            return List.of();
        }
        return mapper.selectList(new LambdaQueryWrapper<ArEInvoice>()
                .eq(ArEInvoice::getVoucherNo, voucherNo)
                .eq(ArEInvoice::getParseStatus, "PARSED")
                .orderByDesc(ArEInvoice::getCreatedAt));
    }

    /** 管理端分页。 */
    public PageResult<ArEInvoice> page(Long pageNum, Long pageSize, String voucherNo, String invoiceNo) {
        long pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        long ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 200);
        LambdaQueryWrapper<ArEInvoice> qw = new LambdaQueryWrapper<>();
        if (voucherNo != null && !voucherNo.isBlank()) {
            qw.like(ArEInvoice::getVoucherNo, voucherNo);
        }
        if (invoiceNo != null && !invoiceNo.isBlank()) {
            qw.like(ArEInvoice::getInvoiceNo, invoiceNo);
        }
        qw.orderByDesc(ArEInvoice::getCreatedAt);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<ArEInvoice> p =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(pn, ps);
        var result = mapper.selectPage(p, qw);
        return PageResult.of(result.getRecords(), result.getTotal(), pn, ps);
    }

    /** 单张明细（含原始XML）。 */
    public ArEInvoice detail(Long id) {
        ArEInvoice row = mapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "数电票不存在：" + id);
        }
        return row;
    }

    /** 供穿透页展示的精简 VO（不返回原始XML，避免前端包体过大）。 */
    public Map<String, Object> briefView(Long id) {
        ArEInvoice e = detail(id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("invoiceNo", e.getInvoiceNo());
        m.put("invoiceDate", e.getInvoiceDate());
        m.put("sellerName", e.getSellerName());
        m.put("sellerTaxNo", e.getSellerTaxNo());
        m.put("buyerName", e.getBuyerName());
        m.put("amountExclTax", e.getAmountExclTax());
        m.put("taxAmount", e.getTaxAmount());
        m.put("amountInclTax", e.getAmountInclTax());
        m.put("voucherNo", e.getVoucherNo());
        m.put("contentHash", e.getContentHash());
        m.put("parseStatus", e.getParseStatus());
        return m;
    }
}
