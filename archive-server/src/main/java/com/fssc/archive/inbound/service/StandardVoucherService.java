package com.fssc.archive.inbound.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.event.AutoArchiveEvent;
import com.fssc.archive.document.service.AutoArchiveService;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.dto.StandardVoucherReceipt;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.inbound.service.standard.StandardVoucherParserRegistry;
import com.fssc.archive.integration.AccountingSystemPort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class StandardVoucherService {

    private static final int MAX_CONTENT_BYTES = 8 * 1024 * 1024;

    private final ArStandardVoucherMapper mapper;
    private final StandardVoucherParserRegistry parsers;
    private final AccountingSystemPort accounting;
    private final ApplicationEventPublisher eventPublisher;
    /** 票面字段级变更留痕（重推改写要素时必记，否则等于允许静默改票）。 */
    private final VoucherChangeLogService changeLogService;
    /** 多因子查重（同一张票挂到另一张凭证下 → 疑似重复，不静默改归属）。 */
    private final VoucherDedupService dedupService;
    /** 票面/入账一致性比对（金额、期间）。 */
    private final VoucherReconcileService reconcileService;

    @Transactional(rollbackFor = Exception.class)
    public StandardVoucherReceipt receive(StandardVoucherKind kind, String xml, String voucherNo,
                                           String sourceFileId, String channelCode) {
        if (xml == null || xml.getBytes(StandardCharsets.UTF_8).length > MAX_CONTENT_BYTES) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子凭证内容不能超过 8MB");
        }
        String hash = sha256(xml);
        ArStandardVoucher row = new ArStandardVoucher();
        row.setVoucherKind(kind.name());
        row.setVoucherNo(voucherNo);
        row.setAccountingVoucherNo(voucherNo);
        row.setSourceFileId(sourceFileId);
        row.setContentHash(hash);
        row.setChannelCode(channelCode);
        row.setRawXml(xml);
        row.setVerifyStatus("HMAC_VERIFIED");
        row.setVerifyMessage("入站通道验签通过；凭证自身数字签名核验待后续标准能力接入");
        row.setCreatedAt(LocalDateTime.now());
        LoginUserRef user = currentUser();
        row.setCreatedBy(user == null ? null : user.userId);
        try {
            StandardVoucherDTO dto = parsers.get(kind).parse(xml);
            row.setVoucherUniqueNo(dto.voucherUniqueNo());
            row.setIssueDate(dto.issueDate());
            row.setAmount(dto.amount());
            row.setTaxAmount(dto.taxAmount());
            row.setCurrency(dto.currency());
            row.setSellerName(dto.sellerName());
            row.setSellerTin(dto.sellerTin());
            row.setBuyerName(dto.buyerName());
            row.setBuyerTin(dto.buyerTin());
            row.setParseStatus("PARSED");
        } catch (Exception error) {
            row.setVoucherUniqueNo("FAILED-" + hash);
            row.setParseStatus("FAILED");
            row.setParseMessage(truncate(error.getMessage()));
        }
        row.setVoucherId(resolveVoucherId(voucherNo));

        ArStandardVoucher existing = find(kind, row.getVoucherUniqueNo());
        if (existing != null) {
            return reapply(kind, existing, row, voucherNo, null, channelCode);
        }
        try {
            mapper.insert(row);
        } catch (DuplicateKeyException error) {
            existing = find(kind, row.getVoucherUniqueNo());
            if (existing == null) {
                throw error;
            }
            return reapply(kind, existing, row, voucherNo, null, channelCode);
        }
        // 新入库同样要判重（防止历史行以其它品类/路径先落库造成同票双挂）
        VoucherDedupService.DedupResult dedup = dedupService.checkStandard(kind, row.getVoucherUniqueNo(),
                voucherNo, row.getId());
        dedupService.applyStandard(row.getId(), dedup);
        reconcileService.run(VoucherChangeLogService.BizType.STANDARD_VOUCHER, row.getId());
        publishAutoArchive(row);
        return receipt(row, false, dedup);
    }

    /**
     * 幂等重推：更新关联信息而不是重复建行。
     *
     * <p>两条硬规则（P0-2 的核心）：</p>
     * <ol>
     *   <li><b>不抢归属</b>：若同一张票已挂在凭证 A，本次推送要挂凭证 B，则<b>不改</b> voucher_no，
     *       只标 SUSPECT 交人工处置——否则先归档的凭证会凭空丢票。</li>
     *   <li><b>改写必留痕</b>：内容摘要/金额/票号等要素发生变化时，逐字段记 old→new 并串哈希链。</li>
     * </ol>
     */
    private StandardVoucherReceipt reapply(StandardVoucherKind kind, ArStandardVoucher existing,
                                           ArStandardVoucher incoming, String voucherNo,
                                           Long submissionId, String channelCode) {
        Map<String, String> before = changeLogService.snapshotStandard(existing);
        String requestedVoucherNo = blankToNull(voucherNo);
        String currentVoucherNo = blankToNull(existing.getVoucherNo());
        VoucherDedupService.DedupResult dedup = dedupService.checkStandard(kind,
                existing.getVoucherUniqueNo(), requestedVoucherNo, existing.getId());
        boolean ownershipConflict = dedup.suspect()
                && requestedVoucherNo != null && currentVoucherNo != null
                && !requestedVoucherNo.equals(currentVoucherNo);

        if (requestedVoucherNo != null && !ownershipConflict) {
            existing.setVoucherNo(requestedVoucherNo);
            existing.setAccountingVoucherNo(requestedVoucherNo);
            existing.setVoucherId(resolveVoucherId(requestedVoucherNo));
        } else if (ownershipConflict) {
            log.warn("[电子凭证] 疑似重复归档：{} 已挂凭证 {}，本次推送要求挂 {}，保持原归属待人工确认",
                    existing.getVoucherUniqueNo(), currentVoucherNo, requestedVoucherNo);
        }
        if (submissionId != null) {
            existing.setSubmissionId(submissionId);
        }
        // 原文被重推替换时内容摘要必须同步，否则「哈希没变」会掩盖内容已变
        if (!Objects.equals(existing.getRawXml(), incoming.getRawXml())) {
            existing.setRawXml(incoming.getRawXml());
            existing.setContentHash(incoming.getContentHash());
        }
        if (incoming.getParseStatus() != null) {
            existing.setParseStatus(incoming.getParseStatus());
            existing.setParseMessage(incoming.getParseMessage());
        }
        existing.setUpdateTime(LocalDateTime.now());

        List<VoucherChangeLogService.FieldChange> changes = changeLogService.diff(before,
                changeLogService.snapshotStandard(existing),
                changeLogService.fieldsOf(VoucherChangeLogService.BizType.STANDARD_VOUCHER));
        if (!changes.isEmpty()) {
            mapper.updateById(existing);
            changeLogService.record(VoucherChangeLogService.BizType.STANDARD_VOUCHER, existing.getId(), changes,
                    "入站重推改写（渠道 " + blankToNull(channelCode) + "）");
        }
        dedupService.applyStandard(existing.getId(), dedup);
        reconcileService.run(VoucherChangeLogService.BizType.STANDARD_VOUCHER, existing.getId());
        publishAutoArchive(existing);
        return receipt(existing, true, dedup);
    }

    public PageResult<ArStandardVoucher> page(Long pageNum, Long pageSize, String voucherNo,
                                               String kind, String parseStatus) {
        return page(pageNum, pageSize, voucherNo, kind, parseStatus, null);
    }

    /**
     * 管理端分页（支持按治理结论筛选）。
     *
     * @param dedupStatus     NORMAL / SUSPECT / CONFIRMED，可空
     */
    public PageResult<ArStandardVoucher> page(Long pageNum, Long pageSize, String voucherNo,
                                               String kind, String parseStatus, String dedupStatus) {
        long pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        long ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 200);
        LambdaQueryWrapper<ArStandardVoucher> query = new LambdaQueryWrapper<>();
        query.select(ArStandardVoucher::getId, ArStandardVoucher::getVoucherKind,
                        ArStandardVoucher::getVoucherUniqueNo, ArStandardVoucher::getVoucherNo,
                        ArStandardVoucher::getVoucherId, ArStandardVoucher::getIssueDate,
                        ArStandardVoucher::getAmount, ArStandardVoucher::getTaxAmount,
                        ArStandardVoucher::getSellerName, ArStandardVoucher::getBuyerName,
                        ArStandardVoucher::getParseStatus, ArStandardVoucher::getCreatedAt,
                        ArStandardVoucher::getDedupStatus, ArStandardVoucher::getDedupMessage,
                        ArStandardVoucher::getReconcileStatus, ArStandardVoucher::getReconcileCheckedAt);
        if (voucherNo != null && !voucherNo.isBlank()) {
            query.like(ArStandardVoucher::getVoucherNo, voucherNo);
        }
        if (kind != null && !kind.isBlank()) {
            query.eq(ArStandardVoucher::getVoucherKind, kind);
        }
        if (parseStatus != null && !parseStatus.isBlank()) {
            query.eq(ArStandardVoucher::getParseStatus, parseStatus);
        }
        if (dedupStatus != null && !dedupStatus.isBlank()) {
            query.eq(ArStandardVoucher::getDedupStatus, dedupStatus.trim().toUpperCase());
        }
        query.orderByDesc(ArStandardVoucher::getCreatedAt);
        Page<ArStandardVoucher> page = new Page<>(pn, ps);
        var result = mapper.selectPage(page, query);
        return PageResult.of(result.getRecords(), result.getTotal(), pn, ps);
    }

    public ArStandardVoucher detail(Long id) {
        ArStandardVoucher row = mapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "电子凭证不存在：" + id);
        }
        return row;
    }

    public List<ArStandardVoucher> listByVoucher(String voucherNo, Long voucherId) {
        LambdaQueryWrapper<ArStandardVoucher> query = new LambdaQueryWrapper<>();
        query.select(ArStandardVoucher::getId, ArStandardVoucher::getVoucherKind,
                        ArStandardVoucher::getVoucherUniqueNo, ArStandardVoucher::getVoucherNo,
                        ArStandardVoucher::getVoucherId, ArStandardVoucher::getIssueDate,
                        ArStandardVoucher::getAmount, ArStandardVoucher::getTaxAmount,
                        ArStandardVoucher::getSellerName, ArStandardVoucher::getSellerTin,
                        ArStandardVoucher::getBuyerName, ArStandardVoucher::getBuyerTin,
                        ArStandardVoucher::getContentHash, ArStandardVoucher::getParseStatus,
                        ArStandardVoucher::getParseMessage, ArStandardVoucher::getVerifyStatus,
                        ArStandardVoucher::getCreatedAt);
        if (voucherId != null) {
            query.and(condition -> {
                condition.eq(ArStandardVoucher::getVoucherId, voucherId);
                if (voucherNo != null && !voucherNo.isBlank()) {
                    condition.or().eq(ArStandardVoucher::getVoucherNo, voucherNo);
                }
            });
        } else if (voucherNo != null && !voucherNo.isBlank()) {
            query.eq(ArStandardVoucher::getVoucherNo, voucherNo);
        } else {
            return List.of();
        }
        return mapper.selectList(query.orderByDesc(ArStandardVoucher::getCreatedAt));
    }

    private ArStandardVoucher find(StandardVoucherKind kind, String uniqueNo) {
        return ArchiveDatabaseDialect.selectFirst(mapper, new LambdaQueryWrapper<ArStandardVoucher>()
                .eq(ArStandardVoucher::getVoucherKind, kind)
                .eq(ArStandardVoucher::getVoucherUniqueNo, uniqueNo));
    }

    private void publishAutoArchive(ArStandardVoucher row) {
        eventPublisher.publishEvent(new AutoArchiveEvent(TenantContext.getTenantId(),
                AutoArchiveService.STANDARD_VOUCHER, row.getId()));
    }

    private Long resolveVoucherId(String voucherNo) {
        if (voucherNo == null || voucherNo.isBlank()) {
            return null;
        }
        try {
            var voucher = accounting.findVoucherByNo(TenantContext.getTenantId(), voucherNo);
            return voucher == null ? null : voucher.voucherId();
        } catch (Exception error) {
            log.warn("[标准凭证] 关联凭证查询失败 voucherNo={}", voucherNo, error);
            return null;
        }
    }

    private LoginUserRef currentUser() {
        var user = UserContext.get();
        return user == null ? null : new LoginUserRef(user.getUserId());
    }

    private StandardVoucherReceipt receipt(ArStandardVoucher row, boolean duplicate) {
        return receipt(row, duplicate, null);
    }

    private StandardVoucherReceipt receipt(ArStandardVoucher row, boolean duplicate,
                                           VoucherDedupService.DedupResult dedup) {
        return new StandardVoucherReceipt(row.getId(), row.getVoucherKind(), row.getVoucherUniqueNo(),
                row.getVoucherNo(), row.getVoucherId(), row.getParseStatus(), row.getParseMessage(), duplicate,
                dedup == null ? VoucherDedupService.NORMAL : dedup.status(),
                dedup == null ? null : dedup.message());
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }

    private static String sha256(String content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 500 ? value : value.substring(0, 500);
    }

    private record LoginUserRef(Long userId) {
    }
}
