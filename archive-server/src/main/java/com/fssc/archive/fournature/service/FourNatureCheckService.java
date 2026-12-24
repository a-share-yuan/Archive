package com.fssc.archive.fournature.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveIntegrityService;
import com.fssc.archive.fournature.entity.ArFourNatureCheck;
import com.fssc.archive.fournature.mapper.ArFourNatureCheckMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.fssc.archive.trust.ArchiveSignatureService;
import com.fssc.archive.trust.ArchiveSignatureService.SignatureResult;
import com.fssc.archive.trust.TimestampService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 四性检测（真实性 / 完整性 / 可用性 / 安全性）。
 *
 * <p>对应 GB/T 39784《电子档案管理系统通用功能要求》的四性检测要求。
 * 原系统只有 MD5 完整性一维，本服务把四维拆成独立可判定的检测项，
 * 每维给出判定依据与得分，汇总为一份可导出的 HTML 报告。</p>
 *
 * <p><b>检测口径</b>：</p>
 * <ul>
 *   <li><b>真实性</b>：来源单据是否可追溯 → 内容哈希是否一致 → 是否有可信电子证据
 *       （数电票结构化要素等）。未接入第三方时间戳/验签时如实标注为 WARN，
 *       不虚构"已验签"结论。</li>
 *   <li><b>完整性</b>：快照哈希是否存在、重算是否一致、卷内件是否非空、目录必填项是否齐全。</li>
 *   <li><b>可用性</b>：是否有可读载体、格式是否在可识别白名单内、本地文件是否真实落盘且非空。</li>
 *   <li><b>安全性</b>：租户归属是否明确、内容是否被篡改、存储路径是否越界、操作主体是否可识别。</li>
 * </ul>
 *
 * <p>检测失败不抛异常：结论落 FAIL 并留痕，由调用方（归档门禁）决定是否阻断。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FourNatureCheckService {

    /** 可识别的电子载体格式（可用性判定白名单）。 */
    private static final Set<String> USABLE_FORMATS = Set.of(
            "pdf", "ofd", "xml", "jpg", "jpeg", "png", "bmp", "tif", "tiff",
            "zip", "xlsx", "xls", "doc", "docx", "txt", "csv");

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper itemMapper;
    private final ArchiveAttachmentMapper attachmentMapper;
    private final ArchiveIntegrityService integrityService;
    private final ArFourNatureCheckMapper checkMapper;
    private final ArEInvoiceMapper eInvoiceMapper;
    private final ArStandardVoucherMapper standardVoucherMapper;
    private final AccountingSystemPort accounting;
    private final ArchiveSignatureService signatureService;
    private final ArArchiveBoxMapper boxMapper;
    private final ArShelfMapper shelfMapper;

    @Value("${archive.evidence.dir:./data/evidence}")
    private String evidenceDir;

    @Value("${archive.local-files.dir:./data/archive-files}")
    private String localFilesDir;

    /**
     * 对一卷档案执行四性检测并留痕。
     *
     * @param archiveId 档案卷 ID
     * @param trigger   触发来源：MANUAL / ARCHIVE_GATE
     * @param operator  操作人（为空时取当前登录用户）
     * @return 检测记录（已落库）
     */
    public ArFourNatureCheck check(Long archiveId, String trigger, String operator) {
        OpArchive archive = archiveMapper.selectById(archiveId);
        ArFourNatureCheck row = new ArFourNatureCheck();
        row.setArchiveId(archiveId);
        row.setCheckNo("FN" + LocalDateTime.now().format(NO_FMT) + "-" + archiveId);
        row.setCheckTime(LocalDateTime.now());
        row.setTriggerSource(trigger == null ? "MANUAL" : trigger);
        row.setOperator(operator == null || operator.isBlank() ? currentOperator() : operator);

        if (archive == null) {
            row.setArchiveNo(null);
            row.setAuthenticityStatus(ArFourNatureCheck.FAIL);
            row.setAuthenticityDetail("档案不存在或不属于当前租户");
            row.setIntegrityStatus(ArFourNatureCheck.FAIL);
            row.setIntegrityDetail("档案不存在");
            row.setUsabilityStatus(ArFourNatureCheck.FAIL);
            row.setUsabilityDetail("档案不存在");
            row.setSecurityStatus(ArFourNatureCheck.FAIL);
            row.setSecurityDetail("档案不存在");
            row.setOverallStatus(ArFourNatureCheck.FAIL);
            row.setScore(0);
            checkMapper.insert(row);
            return row;
        }

        row.setArchiveNo(archive.getArchiveNo());

        List<OpArchiveItem> items = itemMapper.selectList(
                Wrappers.<OpArchiveItem>lambdaQuery()
                        .eq(OpArchiveItem::getArchiveId, archiveId)
                        .orderByAsc(OpArchiveItem::getSeqNo));
        List<ArchiveAttachment> attachments = attachmentMapper.selectList(
                Wrappers.<ArchiveAttachment>lambdaQuery()
                        .eq(ArchiveAttachment::getArchiveId, archiveId));

        Dimension authenticity = checkAuthenticity(archive, items, attachments);
        Dimension integrity = checkIntegrity(archive, items);
        Dimension usability = checkUsability(archive, items, attachments);
        Dimension security = checkSecurity(archive, attachments, row.getOperator());

        // 未归档卷走「归档前预检」口径：快照哈希尚未固化属于正常中间态，
        // 若照归档后的严格口径判 FAIL，历史卷将永远无法归档（门禁自锁）。
        // 因此预检场景把 FAIL 降为 WARN 并注明原因；真正的归档门禁在哈希固化后执行，仍按严格口径判定。
        boolean preArchive = !notBlank(archive.getIntegrityHash());
        if (preArchive) {
            String why = "档案尚未归档，内容快照哈希将在执行归档时固化";
            authenticity = downgrade(authenticity, why);
            integrity = downgrade(integrity, why);
            usability = downgrade(usability, why);
        }

        row.setAuthenticityStatus(authenticity.status);
        row.setAuthenticityDetail(authenticity.detail);
        row.setIntegrityStatus(integrity.status);
        row.setIntegrityDetail(integrity.detail);
        row.setUsabilityStatus(usability.status);
        row.setUsabilityDetail(usability.detail);
        row.setSecurityStatus(security.status);
        row.setSecurityDetail(security.detail);
        row.setScore(authenticity.score + integrity.score + usability.score + security.score);
        row.setOverallStatus(overall(authenticity, integrity, usability, security));

        checkMapper.insert(row);
        writeReport(row, archive, authenticity, integrity, usability, security);
        log.info("[四性检测] 档案 {} 结论={} 得分={} 真实性={} 完整性={} 可用性={} 安全性={}",
                archive.getArchiveNo(), row.getOverallStatus(), row.getScore(),
                authenticity.status, integrity.status, usability.status, security.status);
        return row;
    }

    /** 取某卷最近一次检测记录。 */
    public ArFourNatureCheck latest(Long archiveId) {
        return ArchiveDatabaseDialect.selectFirst(checkMapper,
                Wrappers.<ArFourNatureCheck>lambdaQuery()
                        .eq(ArFourNatureCheck::getArchiveId, archiveId)
                        .orderByDesc(ArFourNatureCheck::getId));
    }

    /** 检测记录分页。 */
    public Page<ArFourNatureCheck> page(long pageNum, long pageSize, Long archiveId,
                                        String overallStatus, String triggerSource) {
        return checkMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<ArFourNatureCheck>lambdaQuery()
                        .eq(archiveId != null, ArFourNatureCheck::getArchiveId, archiveId)
                        .eq(overallStatus != null && !overallStatus.isBlank(),
                                ArFourNatureCheck::getOverallStatus, overallStatus)
                        .eq(triggerSource != null && !triggerSource.isBlank(),
                                ArFourNatureCheck::getTriggerSource, triggerSource)
                        .orderByDesc(ArFourNatureCheck::getId));
    }

    /** 读取报告 HTML（供下载）。 */
    public String readReport(Long checkId) {
        ArFourNatureCheck row = checkMapper.selectById(checkId);
        if (row == null || row.getReportPath() == null) {
            return null;
        }
        try {
            return Files.readString(Path.of(row.getReportPath()), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            log.warn("[四性检测] 报告读取失败 {}: {}", row.getReportPath(), ex.getMessage());
            return null;
        }
    }

    // ───────────────────────── 四维判定 ─────────────────────────

    /** 真实性：来源可追溯 + 内容未篡改 + 可信电子证据。 */
    private Dimension checkAuthenticity(OpArchive a, List<OpArchiveItem> items,
                                        List<ArchiveAttachment> attachments) {
        int score = 0;
        List<String> notes = new ArrayList<>();
        boolean warn = false;

        boolean traceable = a.getRefId() != null || a.getBillId() != null || a.getVoucherId() != null
                || notBlank(a.getRefNo()) || notBlank(a.getBillNo());
        if (traceable) {
            score += 10;
            notes.add("来源单据可追溯（refNo=" + blankTo(a.getRefNo(), "-")
                    + "，billId=" + blankTo(a.getBillId(), "-")
                    + "，voucherId=" + blankTo(a.getVoucherId(), "-") + "）");
        } else {
            notes.add("来源单据未关联（ref_id/bill_id/voucher_id/ref_no 全空），真实性缺乏溯源依据");
        }

        if (notBlank(a.getIntegrityHash())) {
            if ("MISMATCH".equals(a.getIntegrityStatus())) {
                notes.add("内容哈希校验状态为 MISMATCH，内容疑似被篡改");
            } else {
                score += 9;
                notes.add("内容快照哈希已固化（" + a.getIntegrityHash() + "）");
            }
        } else {
            notes.add("未固化内容快照哈希，无法证明内容未被篡改");
        }

        SignatureResult signature = signatureService.verify(a, attachments);
        a.setSignatureStatus(signature.status());
        a.setSignatureMessage(signature.message());
        archiveMapper.updateById(a);
        if (ArchiveSignatureService.FAIL.equals(signature.status())) {
            return new Dimension(ArFourNatureCheck.FAIL, score,
                    String.join("；", notes) + "；电子签名验签失败：" + signature.message()
                            + "。得分 " + score + "/25", true);
        }

        boolean trustedEvidence = false;
        if (ArchiveSignatureService.PASS.equals(signature.status())) {
            score += 6;
            trustedEvidence = true;
            notes.add("PDF/OFD 电子签名与证书链验证通过：" + signature.message());
        } else {
            warn = true;
            notes.add("电子签名未形成可信结论：" + signature.message());
        }

        if (TimestampService.VERIFIED.equals(a.getTsaStatus())) {
            if (!trustedEvidence) {
                score += 6;
            }
            trustedEvidence = true;
            notes.add("RFC 3161 时间戳验证通过（序列号 " + a.getTsaSerialNumber()
                    + "，签发时间 " + blankTo(a.getTsaIssuedAt(), "-") + "）");
        } else if (notBlank(a.getTsaStatus()) && !TimestampService.NOT_CONFIGURED.equals(a.getTsaStatus())
                && !TimestampService.DISABLED.equals(a.getTsaStatus())) {
            warn = true;
            notes.add("可信时间戳未通过：" + blankTo(a.getTsaMessage(), a.getTsaStatus()));
        }

        if (!trustedEvidence && a.getRefId() != null) {
            ArStandardVoucher standard = standardVoucherMapper.selectById(a.getRefId());
            if (standard != null) {
                if ("FAILED".equals(standard.getParseStatus())) {
                    return new Dimension(ArFourNatureCheck.FAIL, score,
                            String.join("；", notes) + "；电子凭证解析失败："
                                    + blankTo(standard.getParseMessage(), "原文结构不符合所选品类标准")
                                    + "。得分 " + score + "/25", true);
                }
                if ("PARSED".equals(standard.getParseStatus())) {
                    score += 6;
                    trustedEvidence = true;
                    notes.add("电子凭证已按会计数据标准解析并保留原始 XML（凭证唯一号 "
                            + standard.getVoucherUniqueNo() + "）");
                }
            }
        }

        if (!trustedEvidence) {
            String voucherNo = firstVoucherNo(items);
            if (notBlank(voucherNo)) {
                Long cnt = eInvoiceMapper.selectCount(Wrappers.<ArEInvoice>lambdaQuery()
                        .eq(ArEInvoice::getVoucherNo, voucherNo));
                if (cnt != null && cnt > 0) {
                    score += 6;
                    notes.add("存在数电票结构化要素与原始 XML（凭证号 " + voucherNo + "），可作为真实性佐证");
                }
            }
            warn = true;
            notes.add("未接入或未通过第三方时间戳/电子签名验签，真实性以「来源可追溯 + 哈希一致」为判据");
        }

        String status = score >= 20 ? ArFourNatureCheck.PASS
                : score >= 12 ? ArFourNatureCheck.WARN : ArFourNatureCheck.FAIL;
        if (warn && ArFourNatureCheck.PASS.equals(status)) {
            status = ArFourNatureCheck.WARN;
        }
        return new Dimension(status, score, String.join("；", notes) + "。得分 " + score + "/25");
    }

    /** 完整性：快照存在 + 重算一致 + 卷内件非空 + 目录必填齐全。 */
    private Dimension checkIntegrity(OpArchive a, List<OpArchiveItem> items) {
        int score = 0;
        List<String> notes = new ArrayList<>();

        if (notBlank(a.getIntegrityHash())) {
            score += 8;
            notes.add("快照哈希存在");
            try {
                if (integrityService.matches(a, a.getIntegrityHash())) {
                    score += 10;
                    notes.add("重算哈希与固化值一致");
                } else {
                    notes.add("重算哈希与固化值不一致，内容已变化");
                    return new Dimension(ArFourNatureCheck.FAIL, score,
                            String.join("；", notes) + "。得分 " + score + "/25");
                }
            } catch (Exception ex) {
                notes.add("重算快照失败：" + ex.getMessage());
            }
        } else {
            notes.add("未固化快照哈希");
        }

        if (items != null && !items.isEmpty()) {
            score += 4;
            notes.add("卷内件 " + items.size() + " 件");
        } else {
            notes.add("卷内无件，内容为空");
        }

        List<String> missing = new ArrayList<>();
        if (!notBlank(a.getArchiveNo())) missing.add("档案编号");
        if (!notBlank(a.getArchiveType())) missing.add("档案类型");
        if (a.getArchiveYear() == null) missing.add("归档年度");
        if (!notBlank(a.getArchivePeriod())) missing.add("归档期间");
        if (missing.isEmpty()) {
            score += 3;
            notes.add("目录必填项齐全");
        } else {
            notes.add("目录必填项缺失：" + String.join("、", missing));
        }

        String status = score >= 20 ? ArFourNatureCheck.PASS
                : score >= 12 ? ArFourNatureCheck.WARN : ArFourNatureCheck.FAIL;
        return new Dimension(status, score, String.join("；", notes) + "。得分 " + score + "/25");
    }

    /** 可用性：有载体 + 格式可识别 + 本地文件真实可读；纸质载体按实物位置判定。 */
    private Dimension checkUsability(OpArchive a, List<OpArchiveItem> items, List<ArchiveAttachment> attachments) {
        int score = 0;
        List<String> notes = new ArrayList<>();

        Set<Long> remoteIds = new LinkedHashSet<>();
        if (a.getFileId() != null) {
            remoteIds.add(a.getFileId());
        }
        int localRefs = 0;
        if (items != null) {
            for (OpArchiveItem it : items) {
                for (String ref : splitRefs(it.getFileIds())) {
                    if (ref.startsWith("local:")) {
                        localRefs++;
                    } else {
                        try {
                            remoteIds.add(Long.valueOf(ref));
                        } catch (NumberFormatException ignored) {
                            // 非法引用跳过，不影响可用性整体判定
                        }
                    }
                }
            }
        }
        int totalCarriers = remoteIds.size() + localRefs;
        boolean paper = "PAPER".equalsIgnoreCase(a.getCarrierType());

        // 纯纸质卷：可用性由实物位置（库房/货架/排/列/层/盒号）保障——
        // 纸质载体本就没有电子文件，不能拿"无电子载体"判不通过，否则所有纸质卷都会被拦。
        if (paper && totalCarriers == 0) {
            String location = physicalLocation(a);
            if (notBlank(location)) {
                notes.add("纸质载体，实物位置已登记（" + location + "），可定位调阅");
                return new Dimension(ArFourNatureCheck.PASS, 25,
                        String.join("；", notes) + "。得分 25/25");
            }
            notes.add("纸质载体，但实物位置未登记（库房/货架/排/列/层/盒号缺失），实物无法定位调阅");
            return new Dimension(ArFourNatureCheck.WARN, 12,
                    String.join("；", notes) + "。得分 12/25");
        }

        if (totalCarriers > 0) {
            score += 10;
            notes.add("可读载体 " + totalCarriers + " 个（远端 " + remoteIds.size() + "，本地 " + localRefs + "）");
        } else if (attachments != null && !attachments.isEmpty()) {
            score += 6;
            notes.add("仅登记附件 " + attachments.size() + " 个，卷内件未挂接载体");
        } else {
            notes.add("无可读载体：卷内件未挂接任何电子文件");
        }

        // 格式白名单
        List<String> badFormat = new ArrayList<>();
        int checkedFormat = 0;
        if (attachments != null) {
            for (ArchiveAttachment at : attachments) {
                String ext = extOf(at.getFileName());
                if (ext == null) {
                    continue;
                }
                checkedFormat++;
                if (!USABLE_FORMATS.contains(ext)) {
                    badFormat.add(at.getFileName());
                }
            }
        }
        if (checkedFormat > 0 && badFormat.isEmpty()) {
            score += 8;
            notes.add("附件格式均在可识别白名单内（" + checkedFormat + " 个）");
        } else if (checkedFormat > 0) {
            score += 3;
            notes.add("存在不可识别的附件格式：" + String.join("、", badFormat));
        } else {
            score += 4;
            notes.add("无本地附件可校验格式（远端载体格式由会计系统保证）");
        }

        // 本地文件物理可读性
        if (localRefs > 0) {
            int readable = 0;
            List<String> missingFiles = new ArrayList<>();
            if (attachments != null) {
                Path root = Path.of(localFilesDir).toAbsolutePath().normalize();
                for (ArchiveAttachment at : attachments) {
                    if (at.getFileUrl() == null || at.getFileUrl().isBlank()) {
                        continue;
                    }
                    Path p = root.resolve(at.getFileUrl()).normalize();
                    if (!p.startsWith(root) || !Files.isRegularFile(p)) {
                        missingFiles.add(at.getFileName());
                        continue;
                    }
                    try {
                        if (Files.size(p) > 0) {
                            readable++;
                        } else {
                            missingFiles.add(at.getFileName() + "（空文件）");
                        }
                    } catch (IOException ex) {
                        missingFiles.add(at.getFileName());
                    }
                }
            }
            if (readable >= localRefs && readable > 0) {
                score += 7;
                notes.add("本地文件实体均存在且非空（" + readable + " 个）");
            } else if (readable > 0) {
                score += 3;
                notes.add("本地文件部分缺失：" + String.join("、", missingFiles));
            } else {
                notes.add("本地文件实体缺失或为空：" + String.join("、", missingFiles));
            }
        } else {
            score += 7;
            notes.add("无本地存储文件需校验");
        }

        String status = score >= 20 ? ArFourNatureCheck.PASS
                : score >= 12 ? ArFourNatureCheck.WARN : ArFourNatureCheck.FAIL;
        return new Dimension(status, score, String.join("；", notes) + "。得分 " + score + "/25");
    }

    /**
     * 纸质卷的实物位置：优先取建档时登记的原件保管地点 {@code paper_location}；
     * 未填时按真实取件路径 {@code op_archive.box_id → ar_archive_box → ar_shelf} 拼出库位与盒号。
     *
     * <p>手工建卷选盒后 {@code paper_location} 会被有意置空（位置由盒位承载），
     * 只用 paper_location 判定会把已入柜的纸质卷误报为“实物位置未登记”。</p>
     */
    private String physicalLocation(OpArchive a) {
        if (notBlank(a.getPaperLocation())) {
            return a.getPaperLocation();
        }
        if (a.getBoxId() == null) {
            return null;
        }
        ArArchiveBox box = boxMapper.selectById(a.getBoxId());
        if (box == null || !notBlank(box.getBoxNo())) {
            return null;
        }
        ArShelf shelf = null;
        if (box.getShelfId() != null) {
            shelf = shelfMapper.selectById(box.getShelfId());
        }
        StringBuilder sb = new StringBuilder();
        if (shelf != null) {
            if (notBlank(shelf.getAreaName())) {
                sb.append(shelf.getAreaName()).append(' ');
            }
            if (notBlank(shelf.getShelfCode())) {
                sb.append(shelf.getShelfCode()).append(' ');
            }
        } else if (notBlank(box.getShelfCode())) {
            sb.append(box.getShelfCode()).append(' ');
        }
        sb.append("档案盒 ").append(box.getBoxNo());
        return sb.toString();
    }

    /** 安全性：租户明确 + 未被篡改 + 路径不越界 + 主体可识别。 */
    private Dimension checkSecurity(OpArchive a, List<ArchiveAttachment> attachments, String operator) {
        int score = 0;
        List<String> notes = new ArrayList<>();

        if (a.getTenantId() != null) {
            score += 6;
            notes.add("租户归属明确（tenantId=" + a.getTenantId() + "）");
        } else {
            notes.add("租户归属缺失，存在越权风险");
        }

        if ("MISMATCH".equals(a.getIntegrityStatus())) {
            notes.add("内容哈希校验为 MISMATCH，存在篡改风险");
        } else {
            score += 8;
            notes.add("归档后未发现内容篡改记录");
        }

        // 存储路径越界检查（防目录穿越）
        boolean pathOk = true;
        if (attachments != null && !attachments.isEmpty()) {
            Path root = Path.of(localFilesDir).toAbsolutePath().normalize();
            for (ArchiveAttachment at : attachments) {
                if (at.getFileUrl() == null || at.getFileUrl().isBlank()) {
                    continue;
                }
                Path p = root.resolve(at.getFileUrl()).normalize();
                if (!p.startsWith(root)) {
                    pathOk = false;
                    notes.add("附件 " + at.getFileName() + " 存储路径越界");
                    break;
                }
            }
        }
        if (pathOk) {
            score += 5;
            notes.add("存储路径均在受控目录内");
        }

        if (notBlank(operator)) {
            score += 6;
            notes.add("操作主体可识别（" + operator + "），检测动作已留痕");
        } else {
            notes.add("操作主体不可识别");
        }

        String status = score >= 20 ? ArFourNatureCheck.PASS
                : score >= 12 ? ArFourNatureCheck.WARN : ArFourNatureCheck.FAIL;
        return new Dimension(status, score, String.join("；", notes) + "。得分 " + score + "/25");
    }

    /** 预检场景把 FAIL 降为 WARN（不改变得分，只改结论，并注明原因）。 */
    private static Dimension downgrade(Dimension d, String why) {
        if (d.blocking || !ArFourNatureCheck.FAIL.equals(d.status)) {
            return d;
        }
        return new Dimension(ArFourNatureCheck.WARN, d.score,
                d.detail + "（" + why + "，故本次预检不判不通过）");
    }

    private static String overall(Dimension... dims) {        boolean warn = false;
        for (Dimension d : dims) {
            if (ArFourNatureCheck.FAIL.equals(d.status)) {
                return ArFourNatureCheck.FAIL;
            }
            if (ArFourNatureCheck.WARN.equals(d.status)) {
                warn = true;
            }
        }
        return warn ? ArFourNatureCheck.WARN : ArFourNatureCheck.PASS;
    }

    // ───────────────────────── 报告 ─────────────────────────

    private void writeReport(ArFourNatureCheck row, OpArchive archive,
                             Dimension auth, Dimension integ, Dimension usable, Dimension secu) {
        try {
            Path dir = Path.of(evidenceDir, "four-nature").toAbsolutePath();
            Files.createDirectories(dir);
            Path file = dir.resolve(row.getCheckNo() + ".html");
            Files.writeString(file, html(row, archive, auth, integ, usable, secu), StandardCharsets.UTF_8);
            row.setReportPath(file.toString());
            checkMapper.updateById(row);
        } catch (Exception ex) {
            log.warn("[四性检测] 报告落盘失败 {}: {}", row.getCheckNo(), ex.getMessage());
        }
    }

    private String html(ArFourNatureCheck row, OpArchive archive,
                        Dimension auth, Dimension integ, Dimension usable, Dimension secu) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">")
                .append("<title>四性检测报告 ").append(esc(row.getCheckNo())).append("</title>")
                .append("<style>body{font-family:-apple-system,'Segoe UI','Microsoft YaHei',sans-serif;")
                .append("margin:0;padding:32px;background:#f6f7f6;color:#17343b}")
                .append("h1{font-size:20px;margin:0 0 4px}.sub{color:#738488;font-size:12px;margin-bottom:20px}")
                .append("table{width:100%;border-collapse:collapse;background:#fff;")
                .append("box-shadow:0 2px 12px rgba(29,55,58,.08);border-radius:8px;overflow:hidden}")
                .append("th,td{padding:10px 14px;text-align:left;font-size:13px;border-bottom:1px solid #eceeed;")
                .append("vertical-align:top}th{background:#f0f4f2;font-weight:600;width:110px}")
                .append(".tag{display:inline-block;padding:2px 10px;border-radius:10px;font-size:12px;font-weight:600}")
                .append(".PASS{background:#e3f2ea;color:#1d6b4f}.WARN{background:#fdf2df;color:#a56a12}")
                .append(".FAIL{background:#fbe7e6;color:#a33636}")
                .append(".meta td{font-size:12.5px}.score{font-size:16px;font-weight:700;color:#0f6b66}")
                .append("</style></head><body>");
        sb.append("<h1>档案四性检测报告</h1><div class=\"sub\">依据 GB/T 39784《电子档案管理系统通用功能要求》· 报告生成于 ")
                .append(LocalDateTime.now().format(TIME_FMT)).append("</div>");

        sb.append("<table class=\"meta\">")
                .append(tr("检测批次", esc(row.getCheckNo())))
                .append(tr("档案编号", esc(nvl(archive.getArchiveNo()))))
                .append(tr("档案类型", esc(nvl(archive.getArchiveType()))))
                .append(tr("归档期间", esc(nvl(archive.getArchiveYear()) + " / " + nvl(archive.getArchivePeriod()))))
                .append(tr("归档状态", esc(nvl(archive.getArchiveStatus()))))
                .append(tr("检测时间", esc(row.getCheckTime().format(TIME_FMT))))
                .append(tr("检测人", esc(nvl(row.getOperator()))))
                .append(tr("触发来源", "ARCHIVE_GATE".equals(row.getTriggerSource()) ? "归档门禁自动检测" : "手工检测"));
        if (notBlank(archive.getTsaSerialNumber())) {
            sb.append(tr("时间戳序列号", esc(archive.getTsaSerialNumber())));
        }
        if (archive.getTsaIssuedAt() != null) {
            sb.append(tr("时间戳签发时间", esc(archive.getTsaIssuedAt().format(TIME_FMT))));
        }
        if (notBlank(archive.getSignatureStatus())) {
            sb.append(tr("电子签名", esc(archive.getSignatureStatus())));
        }
        sb.append("</table><br>");

        sb.append("<table><tr><th>检测维度</th><th>结论</th><th>判定依据</th></tr>")
                .append(dimRow("真实性", auth))
                .append(dimRow("完整性", integ))
                .append(dimRow("可用性", usable))
                .append(dimRow("安全性", secu))
                .append("</table><br>");

        sb.append("<table class=\"meta\">")
                .append(tr("综合结论", tag(row.getOverallStatus())))
                .append(tr("四性得分", "<span class=\"score\">" + row.getScore() + " / 100</span>"))
                .append(tr("结论说明", overallText(row.getOverallStatus())))
                .append("</table>");
        sb.append("<p style=\"color:#738488;font-size:11.5px;margin-top:18px;line-height:1.7\">")
                .append("说明：真实性维度同时核对来源追溯、内容哈希、PDF/OFD 电子签名与 RFC 3161 时间戳；")
                .append("外部 TSA 不可用或未配置信任证书时如实保留提示，不用本地时间冒充第三方证明。")
                .append("</p></body></html>");
        return sb.toString();
    }

    private static String dimRow(String name, Dimension d) {
        return "<tr><th>" + esc(name) + "</th><td>" + tag(d.status) + "</td><td>"
                + esc(d.detail) + "</td></tr>";
    }

    private static String tag(String status) {
        String s = status == null ? "PENDING" : status;
        String label = switch (s) {
            case ArFourNatureCheck.PASS -> "通过";
            case ArFourNatureCheck.WARN -> "提示";
            case ArFourNatureCheck.FAIL -> "不通过";
            default -> "待检";
        };
        return "<span class=\"tag " + esc(s) + "\">" + esc(label) + "</span>";
    }

    private static String overallText(String status) {
        return switch (status == null ? "" : status) {
            case ArFourNatureCheck.PASS -> "四维检测全部通过，档案可正常归档与调阅。";
            case ArFourNatureCheck.WARN -> "存在提示项（多为未接入第三方验签等外部依赖），不阻断归档，建议按提示补齐。";
            case ArFourNatureCheck.FAIL -> "存在不通过项，内容完整性或可用性不达标，不得归档。";
            default -> "检测未完成。";
        };
    }

    private static String tr(String k, String v) {
        return "<tr><th>" + esc(k) + "</th><td>" + v + "</td></tr>";
    }

    // ───────────────────────── 工具 ─────────────────────────

    private static String currentOperator() {
        try {
            LoginUser u = UserContext.get();
            if (u == null) {
                return "system";
            }
            return notBlank(u.getRealName()) ? u.getRealName()
                    : (notBlank(u.getUsername()) ? u.getUsername() : "system");
        } catch (Exception ex) {
            return "system";
        }
    }

    private static String firstVoucherNo(List<OpArchiveItem> items) {
        if (items == null) {
            return null;
        }
        for (OpArchiveItem it : items) {
            if (notBlank(it.getVoucherNo())) {
                return it.getVoucherNo().trim();
            }
        }
        return null;
    }

    private static List<String> splitRefs(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isBlank()) {
            return out;
        }
        for (String part : s.split(",")) {
            String t = part.trim().replace("\"", "").replace("[", "").replace("]", "");
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static String extOf(String fileName) {
        if (fileName == null) {
            return null;
        }
        int i = fileName.lastIndexOf('.');
        return i < 0 || i == fileName.length() - 1 ? null : fileName.substring(i + 1).toLowerCase();
    }

    private static boolean notBlank(Object v) {
        return v != null && !String.valueOf(v).isBlank();
    }

    private static String blankTo(Object v, String fallback) {
        return notBlank(v) ? String.valueOf(v) : fallback;
    }

    private static String nvl(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** 单维检测结果。 */
    private record Dimension(String status, int score, String detail, boolean blocking) {
        Dimension(String status, int score, String detail) {
            this(status, score, detail, false);
        }
    }
}
