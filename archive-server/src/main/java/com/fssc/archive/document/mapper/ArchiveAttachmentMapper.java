package com.fssc.archive.document.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.document.entity.ArchiveAttachment;

@Mapper
public interface ArchiveAttachmentMapper extends BaseMapper<ArchiveAttachment> {

    /** 软删除：进入回收站（保留附件行，便于按原 ID 恢复件内引用） */
    @Update("UPDATE archive_attachment SET del_flag = 1, deleted_at = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND tenant_id = #{tenantId} AND del_flag = 0")
    int softDelete(@Param("tenantId") Long tenantId, @Param("id") Long id);

    /** 回收站列表（绕过逻辑删除过滤） */
    @Select("SELECT * FROM archive_attachment WHERE tenant_id = #{tenantId} AND del_flag = 1 "
            + "ORDER BY deleted_at DESC, id DESC")
    List<ArchiveAttachment> selectDeleted(@Param("tenantId") Long tenantId);

    @Select("SELECT * FROM archive_attachment WHERE tenant_id = #{tenantId} AND id = #{id} AND del_flag = 1")
    ArchiveAttachment selectDeletedById(@Param("tenantId") Long tenantId, @Param("id") Long id);

    /** 从回收站恢复 */
    @Update("UPDATE archive_attachment SET del_flag = 0, deleted_at = NULL "
            + "WHERE id = #{id} AND tenant_id = #{tenantId} AND del_flag = 1")
    int restoreById(@Param("tenantId") Long tenantId, @Param("id") Long id);

    /** 永久清除（仅回收站行） */
    @Delete("DELETE FROM archive_attachment WHERE id = #{id} AND tenant_id = #{tenantId} AND del_flag = 1")
    int purgeById(@Param("tenantId") Long tenantId, @Param("id") Long id);
}
