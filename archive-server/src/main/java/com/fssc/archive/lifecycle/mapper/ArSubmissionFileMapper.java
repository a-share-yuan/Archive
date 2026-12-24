package com.fssc.archive.lifecycle.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.lifecycle.entity.ArSubmissionFile;

/**
 * 提交单附件 Mapper。
 */
@Mapper
public interface ArSubmissionFileMapper extends BaseMapper<ArSubmissionFile> {
}