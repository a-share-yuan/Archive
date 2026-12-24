package com.fssc.archive.evidence.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.evidence.entity.ArEvidenceDownload;
import com.fssc.archive.evidence.entity.ArEvidencePackage;
import com.fssc.archive.evidence.mapper.ArEvidenceDownloadMapper;
import com.fssc.archive.evidence.mapper.ArEvidencePackageMapper;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.voucher.dto.VoucherTraceVO;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 取证包服务。
 *
 * <p>按凭证集合生成<b>取证包</b>：目录清单与全部电子件打包，
 * 供审计批量打印或下载，无需扫描。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvidencePackageService {

    private final ArEvidencePackageMapper packageMapper;
    private final ArEvidenceDownloadMapper downloadMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper archiveItemMapper;
    private final AccountingSystemPort accounting;
    private final com.fssc.archive.voucher.service.VoucherTraceService voucherTraceService;
    private final com.fssc.archive.document.service.ArchiveLocalFileService localFileService;
    private final com.fssc.archive.document.service.ArchiveSearchIndexService searchIndexService;
    private final EvidencePdfWatermarker pdfWatermarker;

    /** 取证包产物根目录（可由配置覆盖）。 */
    @org.springframework.beans.factory.annotation.Value("${archive.evidence.dir:./data/evidence}")
    private String evidenceDir;

    /**
     * 生成取证包（按凭证集合）。
     *
     * @param voucherIds   凭证 ID 集合
     * @param packageName  取证包名称
     * @param operatorId   生成人
     * @return 取证包记录
     */
    public ArEvidencePackage generate(List<Long> voucherIds, String packageName, Long operatorId) {
        return generate(voucherIds, packageName, operatorId, null);
    }

    /**
     * 生成取证包（优先按穿透页原始查询串重放）。
     *
     * <p><b>为什么不能只按凭证 ID 重放</b>：归档卷的穿透是「业务编号 → 本地已归档卷」命中的，
     * 结果里的 voucherId 是为回填取证的<b>合成负值</b>；拿它再查一次会丢掉卷内件附件，
     * 表现为「页面勾选 5 件、入包 2 件」。有 {@code keyword} 时按同一入口重放，
     * 包内附件与页面所见一致。</p>
     *
     * @param keyword 穿透页原始查询串（业务编号/凭证号）；为空时退回按凭证 ID 重放
     */
    @Transactional
    public ArEvidencePackage generate(List<Long> voucherIds, String packageName, Long operatorId, String keyword) {
        Long tenantId = TenantContext.getTenantId();
        ArEvidencePackage pkg = new ArEvidencePackage();
        pkg.setTenantId(tenantId);
        pkg.setPackageNo("PKG" + System.currentTimeMillis());
        pkg.setPackageName(packageName == null || packageName.isBlank()
                ? "取证包 " + pkg.getPackageNo() : packageName);
        pkg.setScopeJson(String.valueOf(voucherIds));
        pkg.setCreatedBy(operatorId);
        pkg.setCreatedAt(LocalDateTime.now());
        pkg.setBuildStatus("GENERATING");
        pkg.setPrintStatus("PENDING");
        pkg.setItemCount(0);
        pkg.setFileCount(0);
        packageMapper.insert(pkg);

        try {
            // 逐凭证穿透，把电子件本体收进包里。
            // 优先用穿透页原始查询串重放（能带回卷内件附件）；查不到或未传时才按凭证 ID 重放。
            String key = keyword == null ? null : keyword.trim();
            List<VoucherTraceVO> traces = null;
            if (key != null && !key.isBlank()) {
                VoucherTraceVO single = voucherTraceService.traceByVoucherNo(key);
                if (single != null) {
                    traces = new ArrayList<>();
                    traces.add(single);
                }
            }
            if (traces == null) {
                traces = voucherTraceService.traceBatch(voucherIds == null ? List.of() : voucherIds);
            }
            Path dir = Path.of(evidenceDir, pkg.getPackageNo());
            Files.createDirectories(dir);

            StringBuilder catalog = new StringBuilder();
            catalog.append("取证包目录\n");
            catalog.append("包号：").append(pkg.getPackageNo()).append('\n');
            catalog.append("名称：").append(pkg.getPackageName()).append('\n');
            catalog.append("生成时间：").append(LocalDateTime.now()).append('\n');
            catalog.append("凭证件数：").append(traces.size()).append("\n\n");

            // 结构化清单（审计机读用）
            com.fasterxml.jackson.databind.ObjectMapper mapper =
                    new com.fasterxml.jackson.databind.ObjectMapper();
            com.fasterxml.jackson.databind.node.ArrayNode manifestFiles =
                    mapper.createArrayNode();
            int fileCount = 0;   // 成功入包的真实文件数
            int missingCount = 0; // 本体缺失数（清单标注，不静默当成功）
            Set<Long> archiveIds = new LinkedHashSet<>();

            for (VoucherTraceVO t : traces) {
                String voucherFolder = safeFolder(t.getVoucherNo(), String.valueOf(t.getVoucherId()));
                catalog.append("─".repeat(60)).append('\n');
                catalog.append("凭证号：").append(t.getVoucherNo())
                        .append("  期间：").append(t.getPeriod())
                        .append("  金额：").append(t.getAmount()).append('\n');
                if (t.getArchive() != null) {
                    VoucherTraceVO.ArchiveInfoVO archive = t.getArchive();
                    if (archive.getArchiveId() != null) {
                        archiveIds.add(archive.getArchiveId());
                    }
                    catalog.append("档案号：").append(archive.getArchiveNo())
                            .append("  归档状态：").append(archive.getArchiveStatus())
                            .append("  实物位置：").append(archiveLocationText(archive)).append('\n');
                }
                if (t.getAttachments() == null || t.getAttachments().isEmpty()) {
                    catalog.append("  （无电子件）\n");
                    continue;
                }
                int seq = 0;
                for (VoucherTraceVO.AttachmentVO a : t.getAttachments()) {
                    seq++;
                    String declaredName = a.getFileName() == null
                            ? "file-" + a.getFileId() : a.getFileName();
                    catalog.append("  · ").append(declaredName)
                            .append("  文件ID=").append(a.getFileId());
                    if (a.getInvoiceNo() != null) {
                        catalog.append("  发票号=").append(a.getInvoiceNo());
                    }
                    String stored = fetchIntoPackage(dir, voucherFolder, seq, a);
                    com.fasterxml.jackson.databind.node.ObjectNode row = manifestFiles.addObject();
                    row.put("voucherNo", t.getVoucherNo());
                    row.put("archiveNo", t.getArchive() == null ? null : t.getArchive().getArchiveNo());
                    row.put("fileId", String.valueOf(a.getFileId()));
                    row.put("declaredName", declaredName);
                    row.put("invoiceNo", a.getInvoiceNo());
                    row.put("contentHash", a.getContentHash());
                    if (stored != null) {
                        row.put("status", "INCLUDED");
                        row.put("storedPath", stored);
                        fileCount++;
                        catalog.append("  [已入包] ").append(stored).append('\n');
                    } else {
                        row.put("status", "MISSING");
                        row.put("reason", "文件本体无法从来源系统获取");
                        missingCount++;
                        catalog.append("  [本体缺失] 未取得文件字节\n");
                    }
                }
            }

            // 目录清单 + 结构化清单落盘
            Files.writeString(dir.resolve("catalog.txt"), catalog.toString(), StandardCharsets.UTF_8);
            com.fasterxml.jackson.databind.node.ObjectNode manifest = mapper.createObjectNode();
            manifest.put("packageNo", pkg.getPackageNo());
            manifest.put("packageName", pkg.getPackageName());
            manifest.put("generatedAt", LocalDateTime.now().toString());
            manifest.put("voucherCount", traces.size());
            manifest.put("fileIncluded", fileCount);
            manifest.put("fileMissing", missingCount);
            manifest.set("files", manifestFiles);
            Files.writeString(dir.resolve("manifest.json"),
                    mapper.writerWithDefaultPrettyPrinter().writeValueAsString(manifest),
                    StandardCharsets.UTF_8);
            try {
                searchIndexService.indexEvidence(pkg, archiveIds, catalog.toString(),
                        mapper.writeValueAsString(manifest));
            } catch (Exception ex) {
                log.warn("取证包 {} 全文索引失败（不影响包生成）: {}", pkg.getPackageNo(), ex.getMessage());
            }

            pkg.setItemCount(traces.size());
            pkg.setFileCount(fileCount);
            pkg.setFilePath(dir.toString());
            pkg.setRemark("入包 " + fileCount + " 件" + (missingCount > 0 ? "，本体缺失 " + missingCount + " 件" : ""));
            pkg.setBuildStatus("READY");
            packageMapper.updateById(pkg);
            log.info("取证包 {} 生成完成：{} 凭证 / {} 文件本体入包 / {} 缺失",
                    pkg.getPackageNo(), traces.size(), fileCount, missingCount);
        } catch (Exception ex) {
            pkg.setBuildStatus("FAILED");
            pkg.setRemark("生成失败：" + ex.getMessage());
            packageMapper.updateById(pkg);
            log.error("取证包 {} 生成失败: {}", pkg.getPackageNo(), ex.getMessage(), ex);
            throw new IllegalStateException("取证包生成失败：" + ex.getMessage(), ex);
        }
        return pkg;
    }

    /**
     * 取单个附件的文件本体写入包目录，返回包内相对路径；取不到返回 null。
     *
     * <p>两条来源：① 本系统上传的本地件（fileId 为纯数字，先行尝试本地存储）；
     * ② 会计系统来源件（走契约层 downloadFile）。任一成功即止。
     */
    private String fetchIntoPackage(Path pkgDir, String voucherFolder, int seq,
                                    VoucherTraceVO.AttachmentVO att) {
        Long tenantId = TenantContext.getTenantId();
        String declared = att.getFileName() == null || att.getFileName().isBlank()
                ? "file-" + att.getFileId() : att.getFileName();
        String storedName = String.format("%02d_%s", seq, safeFileName(declared));

        // ① 本地存储（本系统上传件）
        if (att.getFileId() != null) {
            try {
                var dl = localFileService.resolveAnyLocalDownload(att.getFileId());
                if (dl != null) {
                    return writeBytes(pkgDir, voucherFolder, storedName, dl.bytes());
                }
            } catch (Exception ex) {
                log.debug("本地取件失败 fileId={}：{}", att.getFileId(), ex.getMessage());
            }
        }

        // ② 会计系统来源件（契约层）
        if (att.getFileId() != null) {
            try {
                AccountingSystemPort.FileBytes fb = accounting.downloadFile(tenantId, att.getFileId());
                if (fb != null && fb.content() != null && fb.content().length > 0) {
                    String name = fb.fileName() == null || fb.fileName().isBlank()
                            ? storedName : String.format("%02d_%s", seq, safeFileName(fb.fileName()));
                    return writeBytes(pkgDir, voucherFolder, name, fb.content());
                }
            } catch (Exception ex) {
                log.warn("来源系统取件失败 fileId={}：{}", att.getFileId(), ex.getMessage());
            }
        }
        return null;
    }

    /** 写字节到凭证子目录，返回包内相对路径。 */
    private String writeBytes(Path pkgDir, String voucherFolder, String storedName, byte[] bytes)
            throws IOException {
        Path folder = pkgDir.resolve(voucherFolder);
        Files.createDirectories(folder);
        Path target = folder.resolve(storedName);
        Files.write(target, bytes);
        return voucherFolder + "/" + storedName;
    }

    /** 文件名/目录名净化：去掉路径分隔符与控制字符，防空目录穿越。 */
    private static String safeFileName(String raw) {
        String s = raw == null ? "未命名" : raw.replace('\\', '/');
        s = s.substring(s.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        if (s.isEmpty() || s.length() > 120) {
            s = "未命名文件";
        }
        return s;
    }

    private static String safeFolder(String voucherNo, String fallback) {
        String s = safeFileName(voucherNo == null || voucherNo.isBlank() ? fallback : voucherNo);
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static String archiveLocationText(VoucherTraceVO.ArchiveInfoVO archive) {
        if ("ELECTRONIC".equals(archive.getCarrierType())) {
            return "电子载体，无实体货位";
        }
        return String.join(" · ",
                valueOrPending(archive.getAreaName(), "库房待登记"),
                valueOrPending(archive.getShelfCode(), "货架待登记"),
                "第 " + valueOrPending(archive.getRowNo(), "—") + " 排",
                "第 " + valueOrPending(archive.getColNo(), "—") + " 列",
                "第 " + valueOrPending(archive.getLayerNo(), "—") + " 层",
                valueOrPending(archive.getBoxNo(), "盒号待登记"));
    }

    private static String valueOrPending(Object value, String fallback) {
        return value == null || value.toString().isBlank() ? fallback : value.toString();
    }

    /**
     * 批量打印：把取证包内的电子件打成 ZIP（可直接送打印机批量出纸）。
     *
     * <p>这是"吧唧一点打印全带走"的落地：一次调用产出单个可打印包。
     *
     * @param packageNo 取证包编号
     * @param out       输出流（由 Controller 绑定到 HTTP 响应）
     */
    public void printPackage(String packageNo, OutputStream out) throws IOException {
        printPackage(packageNo, out, null, null, null, null);
    }

    /**
     * 批量打印/下载取证包，并落下载留痕 + 写入受控水印说明。
     *
     * <p>取证包是受控导出物，ZIP 内附「受控水印说明」记录调阅人、时间、用途，
     * 同时在 {@code ar_evidence_download} 留一行可追溯记录。</p>
     *
     * @param packageNo   取证包编号
     * @param out         输出流
     * @param operator    下载人账号
     * @param operatorName 下载人姓名
     * @param purpose     调阅用途（审计/税务/内控等）
     * @param meta        客户端信息（ip / userAgent），可为 null
     */
    public void printPackage(String packageNo, OutputStream out,
                             String operator, String operatorName, String purpose,
                             DownloadMeta meta) throws IOException {
        ArEvidencePackage pkg = packageMapper.selectOne(new LambdaQueryWrapper<ArEvidencePackage>()
                .eq(ArEvidencePackage::getPackageNo, packageNo));
        if (pkg == null) {
            throw new IllegalArgumentException("取证包不存在：" + packageNo);
        }
        LocalDateTime now = LocalDateTime.now();
        String watermark = watermarkText(pkg, operator, operatorName, purpose, now, meta);
        String pdfWatermark = pdfWatermarkText(operator, operatorName, purpose, now);
        Path dir = Path.of(pkg.getFilePath() == null ? evidenceDir : pkg.getFilePath());
        int zipped = 0;   // 真实电子件数（与 pkg.fileCount 同口径，不含包内清单与受控水印说明）
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            if (!Files.exists(dir)) {
                zip.putNextEntry(new ZipEntry("catalog.txt"));
                zip.write(("取证包 " + packageNo + " 尚未生成电子件").getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                recordDownload(pkg, operator, operatorName, purpose, meta, now, 0);
                return;
            }
            // 递归打包：凭证子目录（记-1/01_xxx.pdf）与根目录的 manifest/catalog 都要进包。
            List<Path> files = new ArrayList<>();
            try (var stream = Files.walk(dir)) {
                stream.filter(Files::isRegularFile)
                        .filter(f -> !f.equals(dir.resolve("00_受控水印说明.txt")))
                        .forEach(files::add);
            }
            // 根目录文件（manifest.json / catalog.txt）排前面，凭证子目录随后
            files.sort((a, b) -> {
                boolean ar = a.getParent().equals(dir);
                boolean br = b.getParent().equals(dir);
                if (ar != br) return ar ? -1 : 1;
                return dir.relativize(a).toString().compareTo(dir.relativize(b).toString());
            });
            // 受控水印说明置顶：打开 ZIP 第一眼就看到谁在什么用途下导出
            zip.putNextEntry(new ZipEntry("00_受控水印说明.txt"));
            zip.write(watermark.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Path f : files) {
                String entryName = dir.relativize(f).toString().replace('\\', '/');
                zip.putNextEntry(new ZipEntry(entryName));
                if (entryName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                    zip.write(pdfWatermarker.watermark(Files.readAllBytes(f), pdfWatermark));
                } else {
                    Files.copy(f, zip);
                }
                zip.closeEntry();
                // 只数真实电子件：包根下的 manifest.json / catalog.txt / 受控水印说明是清单与说明，
                // 不是证据本体（卷内同名的附件仍算）。否则同一包会出现「入包 2 件、下载留痕 4 件」。
                if (!isPackageMetadata(entryName)) {
                    zipped++;
                }
            }
        } catch (IOException ex) {
            pkg.setPrintStatus("PENDING");
            packageMapper.updateById(pkg);
            throw ex;
        }
        pkg.setPrintStatus("PRINTED");
        packageMapper.updateById(pkg);
        recordDownload(pkg, operator, operatorName, purpose, meta, now, zipped);
    }

    /** 受控水印说明正文：包号、调阅人、时间、用途、使用限制。 */
    private String watermarkText(ArEvidencePackage pkg, String operator, String operatorName,
                                 String purpose, LocalDateTime now, DownloadMeta meta) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("════════════════════════════════════════════════════════\n")
                .append("                  受控取证材料 · 使用限制声明\n")
                .append("════════════════════════════════════════════════════════\n\n")
                .append("取证包编号：").append(pkg.getPackageNo()).append('\n')
                .append("取证包名称：").append(nvlText(pkg.getPackageName())).append('\n')
                .append("凭证件数：").append(pkg.getItemCount() == null ? 0 : pkg.getItemCount())
                .append("    电子件数：").append(pkg.getFileCount() == null ? 0 : pkg.getFileCount()).append("\n\n")
                .append("调阅人：").append(nvlText(operatorName) + (operator == null ? "" : "（" + operator + "）")).append('\n')
                .append("调阅时间：").append(now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append('\n')
                .append("调阅用途：").append(nvlText(purpose).isBlank() ? "未填写（请在取证工作台选择用途）" : purpose).append('\n')
                .append("导出来源：").append(meta == null ? "系统" : nvlText(meta.clientIp())).append('\n')
                .append('\n')
                .append("【使用限制】\n")
                .append("1. 本取证包仅限上述用途使用，属受控材料。\n")
                .append("2. 不得裁剪、拼接、篡改包内文件；引用须完整标注取证包编号。\n")
                .append("3. 对外提供须经档案管理部门审批，并保留本说明文件。\n")
                .append("4. 本次下载已记入系统下载留痕（ar_evidence_download），可追溯。\n")
                .append("5. PDF 水印只加在本次导出副本，原始电子件未改写。\n")
                .append("6. manifest.json 的 contentHash 对应原始电子件，不适用于水印副本。\n")
                .append("════════════════════════════════════════════════════════\n");
        return sb.toString();
    }

    /** 包根下的清单/说明文件：不是电子件本体，不计入「文件数」口径 */
    private static boolean isPackageMetadata(String entryName) {
        if (entryName.contains("/")) {
            return false;
        }
        return "manifest.json".equals(entryName)
                || "catalog.txt".equals(entryName)
                || entryName.endsWith("受控水印说明.txt");
    }

    private String pdfWatermarkText(String operator, String operatorName,
                                    String purpose, LocalDateTime now) {
        String person = nvlText(operatorName).isBlank() ? nvlText(operator) : nvlText(operatorName);
        if (operator != null && !operator.isBlank() && !operator.equals(person)) {
            person += "（" + operator + "）";
        }
        String use = nvlText(purpose).isBlank() ? "未填写" : purpose;
        return "受控调阅材料\n调阅人：" + (person.isBlank() ? "未识别" : person)
                + "\n调阅时间：" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                + "\n调阅用途：" + use;
    }

    private void recordDownload(ArEvidencePackage pkg, String operator, String operatorName,
                                String purpose, DownloadMeta meta, LocalDateTime now, int fileCount) {
        try {
            ArEvidenceDownload row = new ArEvidenceDownload();
            row.setPackageId(pkg.getId());
            row.setPackageNo(pkg.getPackageNo());
            row.setOperator(operator);
            row.setOperatorName(operatorName);
            row.setPurpose(purpose);
            row.setClientIp(meta == null ? null : meta.clientIp());
            row.setUserAgent(meta == null ? null : meta.userAgent());
            row.setFileCount(fileCount);
            row.setDownloadTime(now);
            downloadMapper.insert(row);
        } catch (Exception ex) {
            log.warn("取证包 {} 下载留痕写入失败（不阻断下载）: {}", pkg.getPackageNo(), ex.getMessage());
        }
    }

    private static String nvlText(String s) {
        return s == null ? "" : s;
    }

    /** 客户端信息（下载留痕用）。 */
    public record DownloadMeta(String clientIp, String userAgent) {
    }

    /**
     * 归档卷内的电子件清单（供取证包收集）。
     *
     * @param archiveId 档案 ID
     * @return 卷内件
     */
    public List<OpArchiveItem> listVolumeItems(Long archiveId) {
        return archiveItemMapper.selectList(new LambdaQueryWrapper<OpArchiveItem>()
                .eq(OpArchiveItem::getArchiveId, archiveId)
                .orderByAsc(OpArchiveItem::getSeqNo));
    }

    /**
     * 按凭证集合查已归档档案卷（取证包收集用）。
     *
     * @param voucherIds 凭证 ID 集合
     * @return 档案卷
     */
    public List<OpArchive> listArchivesByVoucherIds(List<Long> voucherIds) {
        if (voucherIds == null || voucherIds.isEmpty()) {
            return List.of();
        }
        return archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .in(OpArchive::getVoucherId, voucherIds)
                .eq(OpArchive::getArchiveStatus, "ARCHIVED"));
    }
}
