package com.fssc.archive.rule.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.rule.entity.ArArchiveNoRule;

@Mapper
public interface ArArchiveNoRuleMapper extends BaseMapper<ArArchiveNoRule> {

    @Delete("DELETE FROM ar_archive_no_rule WHERE id = #{id}")
    int hardDelete(@Param("id") Long id);
}
