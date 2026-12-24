package com.fssc.archive.document.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ArchiveAccessLogMapper extends BaseMapper<ArchiveAccessLog> {
}