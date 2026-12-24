package com.fssc.archive.framework.facade;

import com.fssc.archive.integration.model.SysFile;

import java.util.List;

/**
 * 影像/文件 Facade —— 档案域访问会计系统文件能力的唯一出口。
 *
 * <p>只保留档案域真正调用的两个方法，不引入 OCR/PDF 解析依赖：
 * <ul>
 *   <li>{@link #getFileIdsByBillId} —— 取单据附件文件 ID（归档来源件）</li>
 *   <li>{@link #moveFileToArchive} —— 把文件迁入档案存储区</li>
 * </ul>
 *
 * <p>实现见 {@code integration.adapter.ArchiveImageFacadeAdapter}，
 * 底层走 {@code AccountingSystemPort} 契约。
 */
public interface ImageFacade {

    /**
     * 查询业务单据关联的文件 ID 列表。
     *
     * @param billId 业务单据 ID
     * @return 去重后的文件 ID 列表；无附件返回空列表
     */
    List<Long> getFileIdsByBillId(Long billId);

    /**
     * 将文件迁移到归档存储区 ARCHIVE。
     *
     * @param fileId 文件 ID
     * @return 迁移后的文件记录；文件不存在时返回 null
     */
    SysFile moveFileToArchive(Long fileId);
}
