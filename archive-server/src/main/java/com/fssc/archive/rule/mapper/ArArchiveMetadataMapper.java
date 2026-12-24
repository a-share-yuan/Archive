package com.fssc.archive.rule.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.rule.entity.ArArchiveMetadata;

@Mapper
public interface ArArchiveMetadataMapper extends BaseMapper<ArArchiveMetadata> {

    @Delete("<script>DELETE FROM ar_archive_metadata WHERE tenant_id = #{tenantId} AND id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int hardDeleteByIds(@Param("tenantId") Long tenantId, @Param("ids") List<Long> ids);
}
