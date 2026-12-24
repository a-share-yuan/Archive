package com.fssc.archive.evidence.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.evidence.entity.ArEvidenceDownload;

/** 取证包下载留痕 Mapper。 */
@Mapper
public interface ArEvidenceDownloadMapper extends BaseMapper<ArEvidenceDownload> {
}
