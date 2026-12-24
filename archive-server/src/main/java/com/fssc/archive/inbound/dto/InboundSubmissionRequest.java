package com.fssc.archive.inbound.dto;

import java.util.List;

/**
 * 外部业务系统推送提交单请求体。
 *
 * <p>六类来源（FM1-1～FM1-6 + INBOUND）共用此结构，由 {@code sourceType} 区分。
 * 所有文件以<b>元数据清单</b>形式推送（fileId 指向会计系统/文件服务），
 * 文件本体走 {@code POST /api/inbound/file} 单独推送或直接由文件服务共享。
 */
public class InboundSubmissionRequest {

    /** 外部系统业务幂等键（source_type + external_key 唯一） */
    private String externalKey;
    /** 来源类型：FM1_1/FM1_2/FM1_3/FM1_4/FM1_5/FM1_6/INBOUND */
    private String sourceType;
    private String bizType;
    private Long bizId;
    private String bizNo;
    private String title;
    private Integer archiveYear;
    private String carrierType;
    private Long submitterId;

    /** 文件清单 */
    private List<FileItem> files;

    /** 79号令政策判定四条件（外部系统可声明，档案系统仍会独立判定） */
    private Boolean sourceReliable;
    private Boolean processCompliant;
    private Boolean elementsComplete;
    private Boolean tamperProof;
    private Boolean fullYearStart;

    public static class FileItem {
        private String fileId;
        private String fileName;
        private String fileType;
        private String contentHash;
        private Long fileSize;
        private String invoiceNo;

        public String getFileId() { return fileId; }
        public void setFileId(String fileId) { this.fileId = fileId; }
        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        public String getFileType() { return fileType; }
        public void setFileType(String fileType) { this.fileType = fileType; }
        public String getContentHash() { return contentHash; }
        public void setContentHash(String contentHash) { this.contentHash = contentHash; }
        public Long getFileSize() { return fileSize; }
        public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
        public String getInvoiceNo() { return invoiceNo; }
        public void setInvoiceNo(String invoiceNo) { this.invoiceNo = invoiceNo; }
    }

    public String getExternalKey() { return externalKey; }
    public void setExternalKey(String externalKey) { this.externalKey = externalKey; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public String getBizType() { return bizType; }
    public void setBizType(String bizType) { this.bizType = bizType; }
    public Long getBizId() { return bizId; }
    public void setBizId(Long bizId) { this.bizId = bizId; }
    public String getBizNo() { return bizNo; }
    public void setBizNo(String bizNo) { this.bizNo = bizNo; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public Integer getArchiveYear() { return archiveYear; }
    public void setArchiveYear(Integer archiveYear) { this.archiveYear = archiveYear; }
    public String getCarrierType() { return carrierType; }
    public void setCarrierType(String carrierType) { this.carrierType = carrierType; }
    public Long getSubmitterId() { return submitterId; }
    public void setSubmitterId(Long submitterId) { this.submitterId = submitterId; }
    public List<FileItem> getFiles() { return files; }
    public void setFiles(List<FileItem> files) { this.files = files; }
    public Boolean getSourceReliable() { return sourceReliable; }
    public void setSourceReliable(Boolean sourceReliable) { this.sourceReliable = sourceReliable; }
    public Boolean getProcessCompliant() { return processCompliant; }
    public void setProcessCompliant(Boolean processCompliant) { this.processCompliant = processCompliant; }
    public Boolean getElementsComplete() { return elementsComplete; }
    public void setElementsComplete(Boolean elementsComplete) { this.elementsComplete = elementsComplete; }
    public Boolean getTamperProof() { return tamperProof; }
    public void setTamperProof(Boolean tamperProof) { this.tamperProof = tamperProof; }
    public Boolean getFullYearStart() { return fullYearStart; }
    public void setFullYearStart(Boolean fullYearStart) { this.fullYearStart = fullYearStart; }
}
