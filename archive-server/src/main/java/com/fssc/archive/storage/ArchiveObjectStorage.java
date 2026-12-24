package com.fssc.archive.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * 档案对象存储 SPI。当前实现：
 * <ul>
 *   <li>{@code local}：本机目录（默认，兼容既有 {@code archive_attachment.file_url} 裸文件名）；</li>
 *   <li>{@code s3}：S3 兼容对象存储（MinIO / 阿里云 OSS S3 兼容 / AWS S3），使用路径风格与 SigV4 签名。</li>
 * </ul>
 */
public interface ArchiveObjectStorage {

    /** 提供方标识：local / s3 */
    String provider();

    /**
     * 写入对象。来源为已落盘的临时文件，便于大文件流式上传并计算 Content-Length。
     *
     * @param objectKey 单层对象键（如 uuid.pdf）
     * @param source    待上传的临时文件
     * @param size      字节数
     * @param sha256Hex 内容 SHA-256（用于 S3 载荷签名）
     */
    void put(String objectKey, Path source, long size, String sha256Hex) throws IOException;

    /** 读取对象流；调用方负责关闭 */
    InputStream get(String objectKey) throws IOException;

    boolean exists(String objectKey) throws IOException;

    /** 删除对象；对象不存在视为成功 */
    void delete(String objectKey) throws IOException;
}
