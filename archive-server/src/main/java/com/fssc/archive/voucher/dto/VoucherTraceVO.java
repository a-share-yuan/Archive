package com.fssc.archive.voucher.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import lombok.Data;

/**
 * 凭证穿透结果的聚合返回体。
 *
 * <p><b>这是客户诉求的核心数据结构</b>：从凭证出发，一次调用拿全
 * 「原始凭证电子附件 + 档案信息（档案号/货架号/归档状态）」，
 * 审计 / 税务 / 政府会计<b>不必进档案室</b>，也不必先去档案系统查发票号。
 *
 * <p>三层下钻在这一次往返里打通：
 * <pre>
 *   会计凭证 ──→ 原始凭证（电子附件：发票/单据/影像）
 *              └─→ 档案信息（档案号 / 货架号 / 归档状态 / 归档时间）
 * </pre>
 */
@Data
public class VoucherTraceVO {

    /** 凭证 ID */
    private Long voucherId;

    /** 凭证号 */
    private String voucherNo;

    /** 凭证日期 */
    private String voucherDate;

    /** 会计期间（YYYY-MM） */
    private String period;

    /** 凭证金额 */
    private BigDecimal amount;

    /** 来源单据 ID */
    private Long billId;

    /** 来源单据号 */
    private String billNo;

    /** 公司 ID */
    private Long companyId;

    /** 原始凭证电子附件列表。 */
    private List<AttachmentVO> attachments;

    /** 电子凭证会计数据标准结构化要素。 */
    private List<StandardVoucherTraceVO> standardVouchers;

    /** 关联档案信息；该凭证尚未归档时为空。 */
    private ArchiveInfoVO archive;

    /**
     * 是否已归档。未归档时前端应提示"该凭证尚未归档"，而不是渲染空档案卡片。
     */
    private Boolean archived;

    /**
     * 原始凭证附件视图。
     *
     * @param fileId      文件 ID
     * @param fileName    文件名
     * @param fileType    类型（PDF/IMAGE/OFD/XML…）
     * @param fileSize    字节数
     * @param invoiceNo   发票号（可空）
     * @param contentHash 内容摘要（MD5 —— 与会计系统侧 sys_file.file_md5 同口径）
     * @param previewUrl  预览地址（后端已带令牌）
     * @param fromArchive 是否来自档案卷（true＝归档后的件，false＝源单据附件）
     */
    @Data
    public static class AttachmentVO {
        private Long fileId;
        private String fileName;
        private String fileType;
        private Long fileSize;
        private String invoiceNo;
        private String contentHash;
        private String previewUrl;
        private Boolean fromArchive;
    }

    /**
     * 档案信息视图（凭证 → 档案的下钻终点）。
     *
     * @param archiveId    档案 ID
     * @param archiveNo    档案编号
     * @param archiveType  档案类型
     * @param archiveStatus 归档状态（PENDING/ARCHIVING/ARCHIVED/DISPOSED）
     * @param carrierType  载体类型（PAPER/ELECTRONIC）
     * @param boxId        档案盒 ID
     * @param boxNo        盒号
     * @param shelfId      库位 ID
     * @param shelfCode    货架号（真实库位；电子件为空）
     * @param areaName     库房/区域名称
     * @param rowNo        排
     * @param colNo        列
     * @param layerNo      层
     * @param paperLocation 无实体盒位时的原件保管地点
     * @param archivePeriod 档案期间
     * @param archivedAt   归档时间
     * @param integrityStatus 完整性状态（VERIFIED/MISMATCH/UNKNOWN）
     * @param retentionYears 保管年限
     */
    @Data
    public static class ArchiveInfoVO {
        private Long archiveId;
        private String archiveNo;
        private String archiveType;
        private String archiveStatus;
        private String carrierType;
        private Long boxId;
        private String boxNo;
        private Long shelfId;
        private String shelfCode;
        private String areaName;
        private Integer rowNo;
        private Integer colNo;
        private Integer layerNo;
        private String paperLocation;
        private String archivePeriod;
        private LocalDateTime archivedAt;
        private String integrityStatus;
        private Integer retentionYears;
    }
}
