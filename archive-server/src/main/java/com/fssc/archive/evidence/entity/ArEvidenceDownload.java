package com.fssc.archive.evidence.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 取证包下载留痕。
 *
 * <p>审计/税务调阅的取证包属于受控导出物，每一次下载都要能回答
 * 「谁、何时、为何用途、从哪个 IP」拿走了多少文件，与 ZIP 内的受控水印说明对应。</p>
 */
@Data
@TableName("ar_evidence_download")
public class ArEvidenceDownload implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    @TableField("package_id")
    private Long packageId;

    @TableField("package_no")
    private String packageNo;

    @TableField("operator")
    private String operator;

    @TableField("operator_name")
    private String operatorName;

    @TableField("purpose")
    private String purpose;

    @TableField("client_ip")
    private String clientIp;

    @TableField("user_agent")
    private String userAgent;

    @TableField("file_count")
    private Integer fileCount;

    @TableField("download_time")
    private LocalDateTime downloadTime;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableLogic
    @TableField("del_flag")
    private Integer delFlag;
}
