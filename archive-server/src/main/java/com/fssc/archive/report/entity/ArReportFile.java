package com.fssc.archive.report.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 清册/报表生成记录（ar_report_file）。
 *
 * <p>每次生成都留一条记录与磁盘文件，保证「谁、何时、什么条件、生成了什么」可追溯；
 * 同一条件重复生成产生新编号，旧文件仍可下载。</p>
 */
@Data
@TableName("ar_report_file")
public class ArReportFile implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** TRANSFER_LIST / HOLDING_LIST / DESTROY_LIST / ANNUAL */
    private String reportType;

    private String reportNo;

    private String title;

    private String paramsJson;

    private Integer rowCount;

    private String fileName;

    private String filePath;

    private String fileHash;

    /** CSV / PDF */
    private String format;

    private Long generatedBy;

    private LocalDateTime generatedAt;

    @TableField(exist = false)
    private String generatedByName;

    @TableField(exist = false)
    private String downloadUrl;
}
