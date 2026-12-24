package com.fssc.archive.evidence.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 取证包实体。
 *
 * <p>按凭证集合生成目录清单与全部电子件，供一次性批量打印或导出。</p>
 */
@Data
@TableName("ar_evidence_package")
public class ArEvidencePackage implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段】 */
    @TableField("tenant_id")
    private Long tenantId;

    /** 取证包编号 */
    @TableField("package_no")
    private String packageNo;

    /** 取证包名称 */
    @TableField("package_name")
    private String packageName;

    /** 范围条件 JSON（凭证 ID 集合 / 期间 / 类型等） */
    @TableField("scope_json")
    private String scopeJson;

    /** 件数 */
    @TableField("item_count")
    private Integer itemCount;

    /** 文件总数 */
    @TableField("file_count")
    private Integer fileCount;

    /** 打包产物路径（ZIP/PDF 合册） */
    @TableField("file_path")
    private String filePath;

    /** 生成状态：GENERATING 生成中 / READY 就绪 / FAILED 失败 */
    @TableField("build_status")
    private String buildStatus;

    /** 打印状态：PENDING 待打印 / PRINTED 已打印 */
    @TableField("print_status")
    private String printStatus;

    /** 生成人 */
    @TableField("created_by")
    private Long createdBy;

    /** 生成时间 */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 备注 */
    @TableField("remark")
    private String remark;

    @TableField("update_time")
    private LocalDateTime updateTime;

    @TableField("del_flag")
    private Integer delFlag;
}
