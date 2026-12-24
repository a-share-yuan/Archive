package com.fssc.archive.lifecycle.entity;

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
 * 提交单附件（收集阶段上传的本地文件）。
 *
 * <p>只保存随机存储名，原始文件名单独保留；转卷前可增删，转卷后只读。</p>
 */
@Data
@TableName("ar_submission_file")
public class ArSubmissionFile implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 租户ID【多租户隔离字段，绝不来自请求体】 */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    @TableField("submission_id")
    private Long submissionId;

    @TableField("file_name")
    private String fileName;

    @TableField("stored_name")
    private String storedName;

    @TableField("file_size")
    private Long fileSize;

    @TableField("content_hash")
    private String contentHash;

    @TableField("created_by")
    private Long createdBy;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}