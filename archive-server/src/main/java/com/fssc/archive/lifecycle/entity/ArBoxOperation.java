package com.fssc.archive.lifecycle.entity;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/**
 * 档案盒级操作台账（封盒/拆封/整盒移库）。
 *
 * <p>ar_boxing 的 archive_id 非空，只承载卷级动作；盒级动作统一落本表，且不可物理删除。</p>
 */
@Data
@TableName("ar_box_operation")
public class ArBoxOperation implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long boxId;

    private String boxNo;

    /** SEAL / UNSEAL / MOVE */
    private String action;

    private Long fromShelfId;

    private String fromShelfCode;

    private Long toShelfId;

    private String toShelfCode;

    private String reason;

    private Long operatorId;

    private LocalDateTime actedAt;

    @TableField(exist = false)
    private String operatorName;
}
