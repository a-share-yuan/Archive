package com.fssc.archive.document.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 档案附件（archive_attachment）。
 *
 * <p><b>挂接层级</b>：附件不是案卷的附属物，而是「件」的组成部分 ——
 * DA/T 22—2015 5.1.1「正文、附件为一件」、5.1.2「正文在前，附件在后」；
 * DA/T 94—2022 16.1 c) 要求同一凭证号下的记账凭证、报销单、发票、其他附件
 * 按序放入同一文件夹并「视为一件」。
 *
 * <p>因此归属以 {@code itemId} 为准：
 * <ul>
 *   <li>{@code itemId != null} ⇒ 件级附件（发票、审批单、合同影像…），卷内目录逐件可见；</li>
 *   <li>{@code itemId == null} ⇒ 卷级附件（卷内目录、备考表、四性检测报告…），整卷共用。</li>
 * </ul>
 *
 * <p>{@code op_archive_item.file_ids} 中的 {@code local:{id}} 只是冗余投影
 * （{@code fileCount} 由它派生），<b>不得</b>反过来当作归属依据 —— 否则按件查附件
 * 要全表扫描逗号串，且无法约束一件多挂、挂到不存在的件上。
 */
@Data
@TableName("archive_attachment")
public class ArchiveAttachment implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 档案ID（案卷） */
    private Long archiveId;

    /** 所属卷内件 op_archive_item.id；NULL = 卷级附件 */
    private Long itemId;

    /** 挂接层级：ITEM=件级 / VOLUME=卷级 */
    private String attachLevel;

    /** 件内顺序号（正文在前、附件在后） */
    private Integer sortNo;

    /** 件内角色：VOUCHER/EXPENSE/INVOICE/CONTRACT/OTHER */
    private String docRole;

    /** 文件类型：PDF/IMAGE/DOC */
    private String fileType;

    /** 文件名 */
    private String fileName;

    /** 文件URL地址 */
    private String fileUrl;

    /** 文件大小（字节） */
    private Long fileSize;

    /** 该附件在件内的起始页（纸质卷装订核对用） */
    private Integer pageFrom;

    /** 该附件页数 */
    private Integer pageCount;

    /** 内容哈希值（MD5 —— 与会计系统侧 sys_file.file_md5 同口径） */
    private String contentHash;

    /** 软删除标记：0=正常，1=回收站（30 天内可恢复） */
    @TableLogic(value = "0", delval = "1")
    @TableField("del_flag")
    private Integer delFlag;

    /** 进入回收站时间 */
    @TableField("deleted_at")
    private LocalDateTime deletedAt;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}