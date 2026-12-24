package com.fssc.archive.framework.log;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("ar_audit_log_chain")
public class ArAuditLogChain {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long chainSeq;
    private String eventType;
    private String hashAlgorithm;
    private String username;
    private String module;
    private String operType;
    private String target;
    private String description;
    private String ip;
    private Boolean success;
    private String errorMessage;
    private String prevHash;
    private String rowHash;
    private String signature;
    private LocalDateTime createTime;
}
