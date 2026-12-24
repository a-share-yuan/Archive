package com.fssc.archive.document.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.document.entity.OpArchive;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 电子会计档案（带 tenant_id） */
@Mapper
public interface OpArchiveMapper extends BaseMapper<OpArchive> {

    /** 物理删除（绕过 @TableLogic，供管理端删除后释放唯一键） */
    @Delete("DELETE FROM op_archive WHERE id = #{id}")
    int hardDelete(@Param("id") Long id);

    /**
     * 跨租户枚举出现过的 tenant_id，供无上下文的定时任务使用。
     * 调用方必须包在 {@code TenantContext.runIgnoreTenant} 内，否则会被租户插件追加条件。
     */
    @Select("SELECT DISTINCT tenant_id FROM op_archive WHERE tenant_id IS NOT NULL AND del_flag = 0")
    List<Long> selectDistinctTenantIds();
}
