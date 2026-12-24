package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.storage.ArchiveStorageRouter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 档案附件服务。
 *
 * <p>挂接模型见 {@link ArchiveAttachment}：<b>件级为主、卷级为辅</b>。
 * 归属字段是 {@code item_id}，{@code op_archive_item.file_ids} 只是冗余投影。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveAttachmentService {

    /** 件级：附件属于某一件（发票、报销单、审批单…）。 */
    public static final String LEVEL_ITEM = "ITEM";
    /** 卷级：整卷共用（卷内目录、备考表、四性报告…）。 */
    public static final String LEVEL_VOLUME = "VOLUME";

    /** 件内角色，顺序即 DA/T 94—2022 16.1 c) 的排列口径。 */
    public static final List<String> DOC_ROLES = List.of(
            "VOUCHER", "EXPENSE", "INVOICE", "CONTRACT", "OTHER");

    private static final String LOCAL_PREFIX = "local:";

    private final ArchiveAttachmentMapper archiveAttachmentMapper;
    private final OpArchiveItemMapper archiveItemMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArchiveSearchIndexService searchIndexService;
    private final ArchiveIntegrityService integrityService;
    private final ArchiveStorageRouter storage;

    /** 卷级附件（兼容旧调用）：不传件号即挂整卷。 */
    @Transactional(rollbackFor = Exception.class)
    public Long addAttachment(Long archiveId, String fileType, String fileName,
                              String fileUrl, Long fileSize, String contentHash) {
        return addAttachment(archiveId, null, fileType, fileName, fileUrl, fileSize, contentHash, null);
    }

    /**
     * 新增附件。{@code itemId} 为空表示卷级附件，否则挂到该件并接在该件队尾。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long addAttachment(Long archiveId, Long itemId, String fileType, String fileName,
                              String fileUrl, Long fileSize, String contentHash, String docRole) {
        if (archiveId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少案卷 ID，附件无法挂接");
        }
        if (itemId != null) {
            requireItemInVolume(archiveId, itemId);
        }
        ArchiveAttachment attachment = new ArchiveAttachment();
        attachment.setArchiveId(archiveId);
        attachment.setItemId(itemId);
        attachment.setAttachLevel(itemId == null ? LEVEL_VOLUME : LEVEL_ITEM);
        attachment.setSortNo(nextSortNo(archiveId, itemId));
        attachment.setDocRole(normalizeRole(docRole, fileName));
        attachment.setFileType(fileType);
        attachment.setFileName(fileName);
        attachment.setFileUrl(fileUrl);
        attachment.setFileSize(fileSize);
        attachment.setContentHash(contentHash);
        attachment.setCreateTime(LocalDateTime.now());
        archiveAttachmentMapper.insert(attachment);
        try {
            searchIndexService.indexAttachment(attachment);
        } catch (Exception ex) {
            log.warn("档案附件 {} 全文索引失败（不影响上传）: {}", attachment.getId(), ex.getMessage());
        }
        if (itemId != null) {
            appendProjection(itemId, LOCAL_PREFIX + attachment.getId());
        }
        resignIfArchived(archiveId);
        log.info("添加档案附件: archiveId={}, itemId={}, attachmentId={}, fileName={}, role={}",
                archiveId, itemId, attachment.getId(), fileName, attachment.getDocRole());
        return attachment.getId();
    }

    /** 某一件下的附件，按件内顺序（正文在前、附件在后）。 */
    public List<ArchiveAttachment> listByItem(Long archiveId, Long itemId) {
        return archiveAttachmentMapper.selectList(new LambdaQueryWrapper<ArchiveAttachment>()
                .eq(ArchiveAttachment::getArchiveId, archiveId)
                .eq(ArchiveAttachment::getItemId, itemId)
                .orderByAsc(ArchiveAttachment::getSortNo)
                .orderByAsc(ArchiveAttachment::getId));
    }

    /** 卷级附件（卷内目录、备考表、检测报告等整卷共用物）。 */
    public List<ArchiveAttachment> listVolumeLevel(Long archiveId) {
        return archiveAttachmentMapper.selectList(new LambdaQueryWrapper<ArchiveAttachment>()
                .eq(ArchiveAttachment::getArchiveId, archiveId)
                .isNull(ArchiveAttachment::getItemId)
                .orderByAsc(ArchiveAttachment::getSortNo)
                .orderByAsc(ArchiveAttachment::getId));
    }

    /** 全卷附件（件级在前按件号、卷级垫后），供汇总视图使用。 */
    public List<ArchiveAttachment> listByArchive(Long archiveId) {
        List<ArchiveAttachment> all = archiveAttachmentMapper.selectList(
                new LambdaQueryWrapper<ArchiveAttachment>()
                        .eq(ArchiveAttachment::getArchiveId, archiveId));
        // 件级按件号排序需要件号，用一次查询换掉 N+1
        java.util.Map<Long, Integer> seqByItem = new java.util.HashMap<>();
        for (OpArchiveItem it : archiveItemMapper.selectList(new LambdaQueryWrapper<OpArchiveItem>()
                .eq(OpArchiveItem::getArchiveId, archiveId))) {
            seqByItem.put(it.getId(), it.getSeqNo() == null ? Integer.MAX_VALUE : it.getSeqNo());
        }
        all.sort((a, b) -> {
            int sa = a.getItemId() == null ? Integer.MAX_VALUE : seqByItem.getOrDefault(a.getItemId(), Integer.MAX_VALUE);
            int sb = b.getItemId() == null ? Integer.MAX_VALUE : seqByItem.getOrDefault(b.getItemId(), Integer.MAX_VALUE);
            if (sa != sb) {
                return Integer.compare(sa, sb);
            }
            int na = a.getSortNo() == null ? 0 : a.getSortNo();
            int nb = b.getSortNo() == null ? 0 : b.getSortNo();
            if (na != nb) {
                return Integer.compare(na, nb);
            }
            return Long.compare(a.getId() == null ? 0 : a.getId(), b.getId() == null ? 0 : b.getId());
        });
        return all;
    }

    /** 件内上移/下移：{@code offset=-1} 上移，{@code 1} 下移。越界静默不动。 */
    @Transactional(rollbackFor = Exception.class)
    public void move(Long archiveId, Long attachmentId, int offset) {
        ArchiveAttachment current = getById(attachmentId);
        if (!archiveId.equals(current.getArchiveId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "该附件不在本案卷，无权调整顺序");
        }
        List<ArchiveAttachment> siblings = current.getItemId() == null
                ? listVolumeLevel(archiveId)
                : listByItem(archiveId, current.getItemId());
        int idx = -1;
        for (int i = 0; i < siblings.size(); i++) {
            if (siblings.get(i).getId().equals(attachmentId)) {
                idx = i;
                break;
            }
        }
        int target = idx + offset;
        if (idx < 0 || target < 0 || target >= siblings.size()) {
            return;
        }
        // 相邻交换后整体重排，避免 sort_no 空洞导致顺序不稳定
        java.util.Collections.swap(siblings, idx, target);
        for (int i = 0; i < siblings.size(); i++) {
            ArchiveAttachment row = siblings.get(i);
            if (!Integer.valueOf(i + 1).equals(row.getSortNo())) {
                row.setSortNo(i + 1);
                archiveAttachmentMapper.update(null,
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ArchiveAttachment>()
                                .eq(ArchiveAttachment::getId, row.getId())
                                .set(ArchiveAttachment::getSortNo, i + 1));
            }
        }
        log.info("调整附件顺序: archiveId={}, attachmentId={}, offset={}", archiveId, attachmentId, offset);
    }

    /** 改件内角色（记账凭证/报销单/发票/合同/其他）。 */
    @Transactional(rollbackFor = Exception.class)
    public void updateRole(Long archiveId, Long attachmentId, String docRole) {
        ArchiveAttachment current = getById(attachmentId);
        if (!archiveId.equals(current.getArchiveId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "该附件不在本案卷，无权修改");
        }
        archiveAttachmentMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ArchiveAttachment>()
                        .eq(ArchiveAttachment::getId, attachmentId)
                        .set(ArchiveAttachment::getDocRole, normalizeRole(docRole, current.getFileName())));
    }

    /**
     * 设置附件在件内的页区间（起页 + 页数，1 起算）。
     *
     * <p>同一件（或同一卷级层）内的页区间不得重叠；两个参数同时为空表示清除标注。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void updatePages(Long archiveId, Long attachmentId, Integer pageFrom, Integer pageCount) {
        ArchiveAttachment current = getById(attachmentId);
        if (!archiveId.equals(current.getArchiveId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "该附件不在本案卷，无权修改页区间");
        }
        if (pageFrom == null && pageCount == null) {
            archiveAttachmentMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ArchiveAttachment>()
                            .eq(ArchiveAttachment::getId, attachmentId)
                            .set(ArchiveAttachment::getPageFrom, null)
                            .set(ArchiveAttachment::getPageCount, null));
            return;
        }
        if (pageFrom == null || pageCount == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "起页与页数必须同时填写或同时清空");
        }
        if (pageFrom < 1 || pageCount < 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "起页与页数必须为正整数");
        }
        long end = (long) pageFrom + pageCount - 1;
        List<ArchiveAttachment> siblings = current.getItemId() == null
                ? listVolumeLevel(archiveId)
                : listByItem(archiveId, current.getItemId());
        for (ArchiveAttachment other : siblings) {
            if (other.getId().equals(attachmentId) || other.getPageFrom() == null || other.getPageCount() == null) {
                continue;
            }
            long otherFrom = other.getPageFrom();
            long otherEnd = otherFrom + other.getPageCount() - 1L;
            if (pageFrom <= otherEnd && otherFrom <= end) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "页区间与附件「" + other.getFileName() + "」（" + otherFrom + "-" + otherEnd
                                + " 页）重叠，请调整起页或页数");
            }
        }
        archiveAttachmentMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ArchiveAttachment>()
                        .eq(ArchiveAttachment::getId, attachmentId)
                        .set(ArchiveAttachment::getPageFrom, pageFrom)
                        .set(ArchiveAttachment::getPageCount, pageCount));
        log.info("修改附件页区间: archiveId={}, attachmentId={}, pageFrom={}, pageCount={}",
                archiveId, attachmentId, pageFrom, pageCount);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteAttachment(Long attachmentId) {
        ArchiveAttachment attachment = archiveAttachmentMapper.selectById(attachmentId);
        if (attachment == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "附件不存在: " + attachmentId);
        }
        Long tenantId = TenantContext.getTenantId();
        int marked = archiveAttachmentMapper.softDelete(tenantId, attachmentId);
        if (marked == 0) {
            archiveAttachmentMapper.deleteById(attachmentId);
        }
        try {
            searchIndexService.removeAttachment(attachment);
        } catch (Exception ex) {
            log.warn("档案附件 {} 全文索引删除失败: {}", attachmentId, ex.getMessage());
        }
        if (attachment.getItemId() != null) {
            removeProjection(attachment.getItemId(), LOCAL_PREFIX + attachmentId);
        }
        // 删除会在件内留下序号空洞，立即重排，保证「件内顺序」始终是 1..n 连续
        renumber(attachment.getArchiveId(), attachment.getItemId());
        resignIfArchived(attachment.getArchiveId());
        log.info("删除档案附件: attachmentId={}, itemId={}", attachmentId, attachment.getItemId());
    }

    /** 回收站保留天数：删除后 30 天内可恢复，之后禁止恢复。 */
    public static final int RECYCLE_KEEP_DAYS = 30;

    /**
     * 回收站分页：只返回 30 天保留期内的软删除附件（多租户隔离由 TenantContext 传递）。
     */
    public PageResult<ArchiveAttachment> recyclePage(long pageNum, long pageSize) {
        Long tenantId = TenantContext.getTenantId();
        List<ArchiveAttachment> all = archiveAttachmentMapper.selectDeleted(tenantId);
        if (all == null) {
            all = List.of();
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(RECYCLE_KEEP_DAYS);
        List<ArchiveAttachment> visible = all.stream()
                .filter(row -> row.getDeletedAt() == null || !row.getDeletedAt().isBefore(cutoff))
                .toList();
        int size = (int) Math.max(1, Math.min(pageSize, 200));
        int page = (int) Math.max(1, pageNum);
        int from = Math.min((page - 1) * size, visible.size());
        int to = Math.min(from + size, visible.size());
        return PageResult.of(visible.subList(from, to), visible.size(), page, size);
    }

    /**
     * 从回收站恢复：按原 ID 恢复附件行，重新挂回件内 file_ids 投影并重排件内顺序。
     */
    @Transactional(rollbackFor = Exception.class)
    public void restoreAttachment(Long archiveId, Long attachmentId) {
        Long tenantId = TenantContext.getTenantId();
        ArchiveAttachment deleted = archiveAttachmentMapper.selectDeletedById(tenantId, attachmentId);
        if (deleted == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "回收站中不存在该附件：" + attachmentId);
        }
        if (archiveId == null || !archiveId.equals(deleted.getArchiveId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "该附件不属于本案卷，无权恢复");
        }
        if (deleted.getDeletedAt() != null
                && deleted.getDeletedAt().isBefore(LocalDateTime.now().minusDays(RECYCLE_KEEP_DAYS))) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "该附件已超过 " + RECYCLE_KEEP_DAYS + " 天回收期，不能恢复");
        }
        if (archiveMapper.selectById(archiveId) == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "原案卷已不存在，无法恢复附件");
        }
        if (deleted.getItemId() != null) {
            requireItemInVolume(archiveId, deleted.getItemId());
        }
        int restored = archiveAttachmentMapper.restoreById(tenantId, attachmentId);
        if (restored == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "附件恢复失败，可能已被清除");
        }
        if (deleted.getItemId() != null) {
            appendProjection(deleted.getItemId(), LOCAL_PREFIX + attachmentId);
        }
        deleted.setDelFlag(0);
        deleted.setDeletedAt(null);
        try {
            searchIndexService.indexAttachment(deleted);
        } catch (Exception ex) {
            log.warn("恢复附件 {} 全文索引失败: {}", attachmentId, ex.getMessage());
        }
        renumber(archiveId, deleted.getItemId());
        resignIfArchived(archiveId);
        log.info("恢复回收站附件: archiveId={}, attachmentId={}, itemId={}",
                archiveId, attachmentId, deleted.getItemId());
    }

    /**
     * 永久清除回收站附件：删除数据库行并尽力清理物理文件/对象存储对象。
     */
    @Transactional(rollbackFor = Exception.class)
    public void purgeAttachment(Long attachmentId) {
        Long tenantId = TenantContext.getTenantId();
        ArchiveAttachment deleted = archiveAttachmentMapper.selectDeletedById(tenantId, attachmentId);
        if (deleted == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "回收站中不存在该附件：" + attachmentId);
        }
        try {
            if (deleted.getFileUrl() != null && !deleted.getFileUrl().isBlank()) {
                storage.delete(deleted.getFileUrl());
            }
        } catch (Exception ex) {
            log.warn("回收站附件 {} 物理文件清理失败: {}", attachmentId, ex.getMessage());
        }
        archiveAttachmentMapper.purgeById(tenantId, attachmentId);
        log.info("永久清除回收站附件: attachmentId={}, file={}", attachmentId, deleted.getFileName());
    }

    /** 附件增删后重算归档卷完整性快照，避免「已归档但哈希未更新」的假异常。 */
    private void resignIfArchived(Long archiveId) {
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null || archive.getIntegrityHash() == null) {
            return;
        }
        archive.setIntegrityHash(integrityService.snapshot(archive));
        archive.setIntegrityStatus("VERIFIED");
        archiveMapper.updateById(archive);
    }

    /** 把某一层（件级或卷级）的 sort_no 重排为 1..n。 */
    private void renumber(Long archiveId, Long itemId) {
        List<ArchiveAttachment> siblings = itemId == null
                ? listVolumeLevel(archiveId)
                : listByItem(archiveId, itemId);
        for (int i = 0; i < siblings.size(); i++) {
            ArchiveAttachment row = siblings.get(i);
            if (!Integer.valueOf(i + 1).equals(row.getSortNo())) {
                archiveAttachmentMapper.update(null,
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ArchiveAttachment>()
                                .eq(ArchiveAttachment::getId, row.getId())
                                .set(ArchiveAttachment::getSortNo, i + 1));
            }
        }
    }

    public ArchiveAttachment getById(Long id) {
        ArchiveAttachment attachment = archiveAttachmentMapper.selectById(id);
        if (attachment == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "附件不存在: " + id);
        }
        return attachment;
    }

    /** 附件归属校验：件必须属于该卷，杜绝跨卷挂接。 */
    private void requireItemInVolume(Long archiveId, Long itemId) {
        OpArchiveItem item = archiveItemMapper.selectById(itemId);
        if (item == null || !archiveId.equals(item.getArchiveId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "卷内件 " + itemId + " 不属于案卷 " + archiveId + "，附件拒绝挂接");
        }
    }

    private int nextSortNo(Long archiveId, Long itemId) {
        List<ArchiveAttachment> siblings = itemId == null
                ? listVolumeLevel(archiveId)
                : listByItem(archiveId, itemId);
        int max = 0;
        for (ArchiveAttachment row : siblings) {
            int n = row.getSortNo() == null ? 0 : row.getSortNo();
            if (n > max) {
                max = n;
            }
        }
        return max + 1;
    }

    /**
     * 角色归一：显式传值优先；未传时按文件名猜（发票/报销/合同/凭证），
     * 猜不中落 OTHER。猜错不影响合规，前端可改；但不猜则所有附件都挤在
     * 「其他附件」，打印卷内目录时体现不出 DA/T 94 的排列顺序。
     */
    static String normalizeRole(String docRole, String fileName) {
        if (docRole != null && !docRole.isBlank()) {
            String upper = docRole.trim().toUpperCase();
            return DOC_ROLES.contains(upper) ? upper : "OTHER";
        }
        if (fileName == null) {
            return "OTHER";
        }
        String n = fileName.toLowerCase();
        if (n.contains("发票") || n.contains("invoice") || n.contains("税")) {
            return "INVOICE";
        }
        if (n.contains("报销") || n.contains("expense") || n.contains("差旅")) {
            return "EXPENSE";
        }
        if (n.contains("合同") || n.contains("contract") || n.contains("协议")) {
            return "CONTRACT";
        }
        if (n.contains("凭证") || n.contains("voucher")) {
            return "VOUCHER";
        }
        return "OTHER";
    }

    /**
     * 维护 {@code op_archive_item.file_ids} 冗余投影。
     *
     * <p>投影只为让 {@code fileCount} 与既有取流链路继续可用；归属仍以 {@code item_id} 为准。
     * 这里用「读-改-写」而非 SQL 拼接，原因是 MySQL 无原生数组追加，且本方法已在事务内。
     */
    private void appendProjection(Long itemId, String ref) {
        OpArchiveItem item = archiveItemMapper.selectById(itemId);
        if (item == null) {
            return;
        }
        Set<String> refs = splitRefs(item.getFileIds());
        if (!refs.add(ref)) {
            return;
        }
        archiveItemMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<OpArchiveItem>()
                .eq(OpArchiveItem::getId, itemId)
                .set(OpArchiveItem::getFileIds, String.join(",", refs))
                .set(OpArchiveItem::getUpdateTime, LocalDateTime.now()));
    }

    private void removeProjection(Long itemId, String ref) {
        OpArchiveItem item = archiveItemMapper.selectById(itemId);
        if (item == null) {
            return;
        }
        Set<String> refs = splitRefs(item.getFileIds());
        if (!refs.remove(ref)) {
            return;
        }
        archiveItemMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<OpArchiveItem>()
                .eq(OpArchiveItem::getId, itemId)
                .set(OpArchiveItem::getFileIds, refs.isEmpty() ? null : String.join(",", refs))
                .set(OpArchiveItem::getUpdateTime, LocalDateTime.now()));
    }

    private static Set<String> splitRefs(String raw) {
        Set<String> out = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.split(",")) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return out;
    }

    /** 卷内目录每件的附件计数：一次查全卷，避免逐件查库。 */
    public java.util.Map<Long, Integer> countByItem(Long archiveId) {
        java.util.Map<Long, Integer> counter = new java.util.LinkedHashMap<>();
        for (ArchiveAttachment row : archiveAttachmentMapper.selectList(
                new LambdaQueryWrapper<ArchiveAttachment>()
                        .eq(ArchiveAttachment::getArchiveId, archiveId)
                        .isNotNull(ArchiveAttachment::getItemId))) {
            counter.merge(row.getItemId(), 1, Integer::sum);
        }
        return counter;
    }

    /** 供前端下拉的角色名称表。 */
    public static List<java.util.Map<String, String>> roleOptions() {
        List<java.util.Map<String, String>> out = new ArrayList<>();
        out.add(java.util.Map.of("value", "VOUCHER", "label", "记账凭证"));
        out.add(java.util.Map.of("value", "EXPENSE", "label", "报销单"));
        out.add(java.util.Map.of("value", "INVOICE", "label", "发票"));
        out.add(java.util.Map.of("value", "CONTRACT", "label", "合同"));
        out.add(java.util.Map.of("value", "OTHER", "label", "其他附件"));
        return out;
    }
}
