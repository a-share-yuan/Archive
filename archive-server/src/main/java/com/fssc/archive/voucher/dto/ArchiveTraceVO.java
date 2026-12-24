package com.fssc.archive.voucher.dto;

import java.time.LocalDate;
import java.util.List;

import lombok.Data;

/**
 * 按档案号调阅的聚合返回体。
 *
 * <p>外部系统（审计 / 税务 / 业务门户）手上往往只有档案号，没有凭证号。
 * 本返回体把「卷级目录信息 + 卷内件清单（含件级档号与凭证号） + 电子附件」一次给全，
 * 与凭证穿透互补：凭证号入口解决“从凭证找档案”，档案号入口解决“拿到档案号回看卷内内容”。
 */
@Data
public class ArchiveTraceVO {

    /** 卷级档案信息（含档案号、货架号、归档状态等），复用凭证穿透的档案视图。 */
    private VoucherTraceVO.ArchiveInfoVO archive;

    /** 卷题名。 */
    private String title;

    /** 卷内件数。 */
    private Integer itemCount;

    /** 卷内件清单（按件号升序）。 */
    private List<ItemVO> items;

    /** 卷内件涉及的凭证号集合（去重），供外部系统一键回溯到凭证入口。 */
    private List<String> voucherNos;

    @Data
    public static class ItemVO {
        private Long itemId;
        private Integer seqNo;
        private String title;
        private String voucherNo;
        private String billNo;
        /** 件级档号（件号维度，区别于卷号）。 */
        private String itemArchiveNo;
        private LocalDate itemDate;
        private List<VoucherTraceVO.AttachmentVO> attachments;
    }
}
