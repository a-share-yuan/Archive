package com.fssc.archive.integration.model;

import java.io.Serializable;

/**
 * 会计系统文件元数据（镜像）。
 *
 * <p>独立档案系统不持有 {@code sys_file} 表，只通过契约层拿到文件元数据快照，
 * 用于卷内文件清单、完整性哈希与下载令牌。
 */
public class SysFile implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String fileName;
    private String filePath;
    private String fileMd5;
    private Long fileSize;
    private String zone;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }

    public String getFileMd5() { return fileMd5; }
    public void setFileMd5(String fileMd5) { this.fileMd5 = fileMd5; }

    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }

    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }
}
