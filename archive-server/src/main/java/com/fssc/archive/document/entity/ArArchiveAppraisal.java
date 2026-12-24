package com.fssc.archive.document.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("ar_archive_appraisal")
public class ArArchiveAppraisal implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String appraisalNo;

    private Long archiveId;

    /** DESTROY 销毁 / RETAIN 续存 */
    private String decision;

    private String opinion;

    private Integer extendYears;

    private LocalDate oldDestroyDate;

    private LocalDate newDestroyDate;

    private Long operatorId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;

    @TableField(exist = false)
    private String archiveNo;

    @TableField(exist = false)
    private String archiveTitle;

    @TableField(exist = false)
    private String operatorName;
}
