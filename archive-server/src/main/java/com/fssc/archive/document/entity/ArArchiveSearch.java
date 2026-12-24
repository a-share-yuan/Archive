package com.fssc.archive.document.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ar_archive_search")
public class ArArchiveSearch {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long tenantId;

    private Long archiveId;

    private String sourceType;

    private Long sourceId;

    private String searchText;

    private LocalDateTime createdAt;
}
