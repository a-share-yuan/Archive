package com.fssc.archive.lifecycle.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.lifecycle.entity.ArFascicle;

@Mapper
public interface ArFascicleMapper extends BaseMapper<ArFascicle> {

    /**
     * 物理删除某卷的分册。
     *
     * <p>重新分册必须物理删除旧行：{@code ar_fascicle} 有
     * {@code UNIQUE KEY (tenant_id, fascicle_no)}，逻辑删除只置 {@code del_flag=1}，
     * 旧分册号仍占着唯一键，同卷二次分册会撞唯一键并被兜底成「系统异常」。</p>
     */
    @Delete("DELETE FROM ar_fascicle WHERE archive_id = #{archiveId}")
    int physicalDeleteByArchive(@Param("archiveId") Long archiveId);
}
