package com.fssc.archive.integration;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 会计系统桩实现（单机 / 开发 / 会计系统未就绪时用）。
 *
 * <p>启用方式：{@code archive.integration.mode=stub}。
 *
 * <p>用途有二：
 * <ol>
 *   <li>让档案系统能<b>独立启动、独立演示</b>，不依赖会计系统在线；</li>
 *   <li>作为<b>接口契约的可执行文档</b>——每个方法的返回语义在此写死，
 *       会计系统对接方照此实现即可对齐。</li>
 * </ol>
 *
 * <p><b>注意</b>：取号（{@link #nextNumber}）在桩模式下用本地计数器兜底，
 * 保证归档链路能跑通；生产必须切 http 模式由会计系统统一发号。
 */
@Component
@ConditionalOnProperty(prefix = "archive.integration", name = "mode", havingValue = "stub")
public class AccountingSystemStubClient implements AccountingSystemPort {

    private final AtomicLong seq = new AtomicLong(1000);

    @Override
    public VoucherBrief findVoucherByNo(Long tenantId, String voucherNo) {
        if (voucherNo == null || voucherNo.isBlank()) {
            return null;
        }
        return new VoucherBrief(seq.incrementAndGet(), voucherNo, "2026-11-25", "2026-11", 1L, null, null);
    }

    @Override
    public VoucherBrief findVoucherById(Long tenantId, Long voucherId) {
        if (voucherId == null) {
            return null;
        }
        return new VoucherBrief(voucherId, "记-" + voucherId, "2026-11-25", "2026-11", 1L, null, null);
    }

    @Override
    public List<SourceAttachment> listVoucherAttachments(Long tenantId, Long voucherId) {
        if (voucherId == null) {
            return List.of();
        }
        return List.of(
                new SourceAttachment(9001L, "原始凭证-" + voucherId + ".pdf", "PDF",
                        "/data/archive/stub/" + voucherId + "/voucher.pdf", 102400L,
                        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                        null, null),
                new SourceAttachment(9002L, "发票-" + voucherId + ".pdf", "PDF",
                        "/data/archive/stub/" + voucherId + "/invoice.pdf", 51200L,
                        "5e884898da28047151d0e56f8dc6292773603d0d6aabbdd62a11ef721d1542d8",
                        "INV-" + voucherId, null));
    }

    @Override
    public List<SourceAttachment> listBillAttachments(Long tenantId, Long billId) {
        if (billId == null) {
            return List.of();
        }
        return listVoucherAttachments(tenantId, billId);
    }

    @Override
    public String resolveUserName(Long tenantId, Long userId) {
        return userId == null ? null : "档案员" + userId;
    }

    @Override
    public List<Long> listUserIdsByRole(Long tenantId, String roleCode) {
        return List.of(1L, 2L);
    }

    @Override
    public Map<Long, String> getFileDigests(Long tenantId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return fileIds.stream().collect(java.util.stream.Collectors.toMap(
                id -> id, id -> "stub-hash-" + id));
    }

    @Override
    public List<com.fssc.archive.integration.model.SysFile> listFiles(Long tenantId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        return fileIds.stream().map(id -> {
            com.fssc.archive.integration.model.SysFile f = new com.fssc.archive.integration.model.SysFile();
            f.setId(id);
            f.setFileName("归档件-" + id + ".pdf");
            f.setFilePath("/data/archive/stub/" + id + ".pdf");
            f.setFileMd5("stub-hash-" + id);
            f.setFileSize(102400L);
            f.setZone("ARCHIVE");
            return f;
        }).toList();
    }

    @Override
    public String createDownloadToken(Long tenantId, Long fileId) {
        return fileId == null ? null : "stub-token-" + fileId;
    }

    /**
     * 桩模式文件本体：生成一份真实可打开的 PDF（最小 PDF 语法），
     * 让取证包在演示环境也含真实文件，而不是只有目录。
     */
    @Override
    public FileBytes downloadFile(Long tenantId, Long fileId) {
        if (fileId == null) {
            return null;
        }
        String text = "DEMO EVIDENCE / 演示取证件\nFile ID: " + fileId
                + "\nTenant: " + tenantId + "\nGenerated: " + java.time.LocalDateTime.now();
        byte[] pdf = StubPdfWriter.write("取证电子件 " + fileId, text);
        return new FileBytes(pdf, "取证件-" + fileId + ".pdf", "application/pdf");
    }

    /** 最小 PDF 生成器（不依赖第三方库，纯标准 PDF 1.4 语法）。 */
    static final class StubPdfWriter {
        static byte[] write(String title, String body) {
            String safeTitle = esc(title);
            String[] lines = body.split("\\n");
            StringBuilder content = new StringBuilder("BT\n/F1 16 Tf\n72 760 Td\n(")
                    .append(safeTitle).append(") Tj\nET\nBT\n/F1 10 Tf\n72 730 Td\n14 TL\n");
            for (String line : lines) {
                content.append('(').append(esc(line)).append(") Tj\nT*\n");
            }
            content.append("ET\n");
            byte[] stream = content.toString().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);

            StringBuilder pdf = new StringBuilder();
            pdf.append("%PDF-1.4\n");
            int[] off = new int[6];
            off[1] = pdf.length();
            pdf.append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
            off[2] = pdf.length();
            pdf.append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
            off[3] = pdf.length();
            pdf.append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] ")
                    .append("/Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>\nendobj\n");
            off[4] = pdf.length();
            pdf.append("4 0 obj\n<< /Length ").append(stream.length).append(" >>\nstream\n");
            pdf.append(new String(stream, java.nio.charset.StandardCharsets.ISO_8859_1));
            pdf.append("endstream\nendobj\n");
            off[5] = pdf.length();
            pdf.append("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");
            int xref = pdf.length();
            pdf.append("xref\n0 6\n0000000000 65535 f \n");
            for (int i = 1; i <= 5; i++) {
                pdf.append(String.format("%010d 00000 n \n", off[i]));
            }
            pdf.append("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n")
                    .append(xref).append("\n%%EOF\n");
            return pdf.toString().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        }

        private static String esc(String s) {
            return s == null ? "" : s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
        }
    }

    @Override
    public boolean isNonCentralArchive(Long tenantId, Long companyId) {
        return false;
    }

    @Override
    public String nextNumber(Long tenantId, String ruleCode) {
        String prefix = switch (ruleCode == null ? "" : ruleCode) {
            case "ARCHIVE_ACCESS" -> "JY";
            case "ARCHIVE_DESTROY" -> "DS";
            default -> "DA";
        };
        return prefix + java.time.LocalDate.now().toString().replace("-", "") + seq.incrementAndGet();
    }

    @Override
    public String startFlow(Long tenantId, String bizType, Long bizId, Long userId, String title) {
        return "STUB-" + bizType + "-" + bizId;
    }

    @Override
    public boolean hasActiveTask(Long tenantId, String bizType, Long bizId) {
        return false;
    }

    @Override
    public Map<Long, String> findArchiveFlowKeys(Long tenantId, String bizType, List<Long> archiveIds) {
        return Collections.emptyMap();
    }

    @Override
    public void recordAudit(Long tenantId, String bizType, Long bizId, String bizNo,
                            String objType, String objId, String action,
                            String beforeJson, String afterJson, String remark) {
        // 桩模式无审计流水
    }

    @Override
    public List<PendingBill> listPendingArchiveBills(Long tenantId, Long companyId, int limit) {
        return List.of(
                new PendingBill(101L, "BX-2026-11-0001", 1L, "2026-11", new java.math.BigDecimal("12800.00"),
                        "记-2026-11-0001", "差旅报销单 BX-2026-11-0001"),
                new PendingBill(102L, "BX-2026-11-0002", 1L, "2026-11", new java.math.BigDecimal("3200.00"),
                        "记-2026-11-0002", "办公采购单 BX-2026-11-0002"));
    }

    @Override
    public BillSnapshot findBillForArchive(Long tenantId, Long billId) {
        if (billId == null) {
            return null;
        }
        return new BillSnapshot(billId, "BX-2026-11-" + billId, 1L, "2026-11",
                new java.math.BigDecimal("12800.00"), "记-2026-11-" + billId,
                "单据 BX-2026-11-" + billId, Boolean.TRUE);
    }

    @Override
    public void markBillArchived(Long tenantId, Long billId) {
        // 桩模式无回写
    }

    @Override
    public SourceAttachment moveFileToArchive(Long tenantId, Long fileId) {
        return new SourceAttachment(fileId, "归档件-" + fileId + ".pdf", "PDF",
                "/data/archive/" + fileId + "/archived.pdf", 102400L,
                "stub-hash-" + fileId, null, null);
    }

    @Override
    public void notify(Long tenantId, List<Long> toUserIds, String title, String content) {
        // 桩模式不发通知
    }
}
