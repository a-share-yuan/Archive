package com.fssc.archive.integration;

/**
 * 源附件（原始凭证电子件）。
 *
 * <p>凭证详情直接展示原始凭证电子附件，支持发票、单据与影像预览，无需按发票号反查。</p>
 *
 * @param fileId   文件 ID
 * @param fileName 文件名
 * @param fileType 文件类型（PDF/IMAGE/OFD/XML/…）
 * @param fileUrl  存储路径
 * @param fileSize 字节数
 * @param contentHash 内容摘要 —— <b>算法为 MD5</b>（会计系统侧 {@code sys_file.file_md5} 的口径）。
 *                     本字段用于卷级完整性哈希的输入清单，两侧同源即自洽；
 *                     <b>不要按 SHA-256 实现</b>，否则与会计系统侧算出的摘要对不上。
 * @param invoiceNo 发票号（可空）
 * @param amount   金额（可空）
 */
public record SourceAttachment(Long fileId,
                               String fileName,
                               String fileType,
                               String fileUrl,
                               Long fileSize,
                               String contentHash,
                               String invoiceNo,
                               java.math.BigDecimal amount) {
}
