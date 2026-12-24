package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.trust.TimestampService;
import com.fssc.archive.trust.TimestampService.TimestampResult;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.datasource.FsscDataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import com.fssc.archive.framework.tenant.TenantContext;

/**
 * 档案完整性快照哈希。
 *
 * <p><b>本类是哈希算式的唯一权威</b>：写入侧（{@code ArchiveService.archive/autoArchive}、
 * {@code BillArchiveService.doArchive}）与校验/对账读侧（{@code verifyIntegrity}、
 * {@code verifyIntegrityFull}、{@code preArchiveFailures}）一律调本方法，
 * 不允许再出现第二套算式。
 *
 * <p><b>算式约束</b>：写入、校验与对账必须共用本方法，避免同卷异值或异卷同值。
 * <ul>
 *   <li>档案主键参与输入，区分同一业务对象的多卷快照；</li>
 *   <li>输入仅包含不可变身份、业务键与内容摘要，排除时间、状态、归属和文案列；</li>
 *   <li>附件清单排序去重，避免查询顺序变化造成误报。</li>
 * </ul>
 *
 * <p><b>v2 算式（确定性 + 可区分 + 内容可验）</b>，串接顺序固定、空值以空串占位：
 * <pre>
 *   ARCHIVE-HASH-V2|id=档案主键|no=档案编号|code=档案编码|type=档案类型|
 *   ref=ref_id|bill=bill_id|vch=voucher_id|refno=关联单号|year=档案年度|period=档案期间|
 *   files=[归档载体清单：fileId:MD5，按 fileId 升序，去重]，files 段前给出条数|
 *   att=[archive_attachment 清单：fileName|contentHash，按字典序，去重]＋条数
 * </pre>
 * 三点取舍：
 * <ul>
 *   <li><b>档案主键入算</b>：不同卷使用不同快照值。哈希对象是<b>这一卷档案的归档快照</b>，
 *       不是「这张单据的内容」——同一单据的多卷档案各自拥有独立快照。</li>
 *   <li><b>不进算式的列</b>：一切时间列（{@code filing_time/archived_at/create_time/update_time/destroy_date}）、
 *       状态列（{@code archive_status/status/integrity_status}）、归属列（{@code company_id/tenant_id}）
 *       与文案列（{@code title/remark}）。理由＝它们要么被后续环节改写
 *       （{@code archive_status/integrity_status/archived_at} 由 FM_ARCHIVE 审批闭环写、
 *       {@code filing_user_id/filing_time} 由 {@code ArchiveFacadeImpl.handleArchiveApproval} 兜底补写），
 *       进算式就会把「正常回写」算成「篡改」；要么与内容无关。
 *       归属/标题若要改，走建档补齐（在 insert 之前），不影响已固化快照。</li>
 *   <li><b>清单排序后入算</b>：{@code related_ids} 的存储顺序取决于查询顺序（附件表/影像表 join），
 *       不排序就会出现「内容没变、顺序变了 ⇒ 哈希变了」的假阳性，故一律升序去重。</li>
 * </ul>
 *
 * <p><b>版本前缀的作用</b>：v2 使用 {@code ARCHIVE-HASH-V2} 与 MD5，v3 使用
 * {@code ARCHIVE-HASH-V3} 与 SM3。dual 模式按已存哈希长度回退校验历史 MD5，
 * 不迁移、不重写历史行；sm 模式只接受 SM3。
 *
 * <p>查询失败（sys_file 查不到／附件表异常）不抛异常——完整性哈希是附加能力，
 * 档案主链路（立卷/审批/检索）不得因它中断；此时以占位段 {@code file:<id>no-md5} 入算，
 * 保证同一卷重算结果稳定。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveIntegrityService {

    /** 历史 MD5 算式版本前缀。 */
    public static final String HASH_VERSION = "ARCHIVE-HASH-V2";
    /** 国密 SM3 算式版本前缀。 */
    public static final String SM3_HASH_VERSION = "ARCHIVE-HASH-V3";

    private final AccountingSystemPort accounting;
    private final ArchiveAttachmentMapper archiveAttachmentMapper;
    private final OpArchiveMapper archiveMapper;
    private final TimestampService timestampService;
    private final ArchiveCryptoService crypto;

    /**
     * 计算一卷档案的完整性快照哈希。
     *
     * @param a 档案行（须已带 {@code id}；未入库的行先 insert 再算，见 {@code BillArchiveService.doArchive}）
     * @return legacy 模式为 32 位 MD5，dual/sm 模式为 64 位 SM3；{@code a} 为 null 时返回 null
     */
    public String snapshot(OpArchive a) {
        return snapshot(a, crypto.writesSm3());
    }

    public boolean matches(OpArchive archive, String storedHash) {
        if (archive == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        if (storedHash.equalsIgnoreCase(snapshot(archive))) {
            return true;
        }
        return crypto.acceptsLegacy() && storedHash.length() == 32
                && storedHash.equalsIgnoreCase(snapshot(archive, false));
    }

    private String snapshot(OpArchive a, boolean sm3) {
        if (a == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(256).append(sm3 ? SM3_HASH_VERSION : HASH_VERSION);
        seg(sb, "id", a.getId());
        seg(sb, "no", a.getArchiveNo());
        seg(sb, "code", a.getArchiveCode());
        seg(sb, "type", a.getArchiveType());
        seg(sb, "ref", a.getRefId());
        seg(sb, "bill", a.getBillId());
        seg(sb, "vch", a.getVoucherId());
        seg(sb, "refno", a.getRefNo());
        seg(sb, "year", a.getArchiveYear());
        seg(sb, "period", a.getArchivePeriod());
        // —— 内容清单 1：归档载体（file_id 主件 + related_ids 关联件），按 fileId 升序去重
        List<String> files = fileDigests(a);
        sb.append("|files=").append(files.size()).append(':').append(String.join(",", files));
        // —— 内容清单 2：档案附件登记（archive_attachment），字典序去重
        List<String> atts = attachmentDigests(a.getId());
        sb.append("|att=").append(atts.size()).append(':').append(String.join(",", atts));
        return crypto.digestHex(sm3 ? ArchiveCryptoService.SM3 : "MD5", sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void applyTimestamp(OpArchive archive) {
        if (archive == null || archive.getId() == null || archive.getIntegrityHash() == null) {
            return;
        }
        TimestampResult result = timestampService.timestamp(archive.getIntegrityHash());
        archive.setTsaStatus(result.status());
        archive.setTsaSerialNumber(result.serialNumber());
        archive.setTsaIssuedAt(result.issuedAt());
        archive.setTsaToken(result.token());
        archive.setTsaMessage(result.message());
        archiveMapper.updateById(archive);
    }

    /** 固定 {@code |key=value} 片段：null/空白一律落成空串，避免 "null" 字面量参与哈希 */
    private static void seg(StringBuilder sb, String key, Object v) {
        sb.append('|').append(key).append('=')
                .append(v == null || "null".equals(String.valueOf(v)) ? "" : String.valueOf(v).trim());
    }

    /**
     * 归档载体清单：主件 {@code file_id} ＋ 关联件 {@code related_ids}（逗号串/JSON 数组串均可解析），
     * 每项取 {@code sys_file.file_md5}；文件不存在或无 MD5 时以 {@code file:<id>no-md5} 占位
     * 占位也是确定的，重算仍自洽。
     */
    private List<String> fileDigests(OpArchive a) {
        TreeSet<String> entries = new TreeSet<>();
        List<Long> ids = new ArrayList<>();
        if (a.getFileId() != null) {
            ids.add(a.getFileId());
        }
        for (Long id : parseIdList(a.getRelatedIds())) {
            if (!ids.contains(id)) {
                ids.add(id);
            }
        }
        // 批量取摘要（契约层一次往返），避免逐文件打库
        java.util.Map<Long, String> digests;
        try {
            digests = accounting.getFileDigests(TenantContext.getTenantId(), ids);
        } catch (Exception ex) {
            log.warn("档案 {} 取载体摘要失败（以占位入算，不阻断归档）: {}", a.getId(), ex.getMessage());
            digests = java.util.Collections.emptyMap();
        }
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            String md5 = digests.get(id);
            if (md5 == null || md5.isBlank()) {
                log.debug("档案 {} 的载体文件 {} 无 MD5，完整性清单以占位入算", a.getId(), id);
            }
            entries.add(id + ":" + (md5 == null || md5.isBlank() ? "no-md5" : md5.trim()));
        }
        return new ArrayList<>(entries);
    }

    /** 档案附件登记清单（{@code archive_attachment} 的 fileName + contentHash），字典序去重 */
    private List<String> attachmentDigests(Long archiveId) {
        TreeSet<String> entries = new TreeSet<>();
        if (archiveId == null) {
            return new ArrayList<>();
        }
        try {
            List<ArchiveAttachment> rows = archiveAttachmentMapper.selectList(
                    new LambdaQueryWrapper<ArchiveAttachment>()
                            .eq(ArchiveAttachment::getArchiveId, archiveId));
            for (ArchiveAttachment t : rows) {
                entries.add((t.getFileName() == null ? "" : t.getFileName().trim())
                        + "|" + (t.getContentHash() == null ? "" : t.getContentHash().trim()));
            }
        } catch (Exception ex) {
            log.warn("档案 {} 取附件清单失败（以已取到的部分入算）: {}", archiveId, ex.getMessage());
        }
        return new ArrayList<>(entries);
    }

    /** {@code related_ids} 解析：兼容 CSV／"[1,2]"／带引号形态，非数字段忽略 */
    static List<Long> parseIdList(String raw) {
        List<Long> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.replaceAll("[\\[\\]\"\\s]", "").split("[,;]")) {
            if (part.isEmpty() || !part.matches("\\d+")) {
                continue;
            }
            try {
                out.add(Long.valueOf(part));
            } catch (NumberFormatException ignored) {
                // 超长数字串＝不是本域主键，跳过
            }
        }
        return out;
    }
}
