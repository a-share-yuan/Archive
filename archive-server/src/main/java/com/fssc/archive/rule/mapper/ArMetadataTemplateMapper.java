package com.fssc.archive.rule.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.rule.entity.ArMetadataTemplate;

@Mapper
public interface ArMetadataTemplateMapper extends BaseMapper<ArMetadataTemplate> {

    @Delete("DELETE FROM ar_metadata_template WHERE id = #{id}")
    int hardDelete(@Param("id") Long id);
}
