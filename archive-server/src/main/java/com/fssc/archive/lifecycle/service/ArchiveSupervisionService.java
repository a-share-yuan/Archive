package com.fssc.archive.lifecycle.service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.service.ArchiveAttachmentService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.lifecycle.entity.ArDestroySupervision;
import com.fssc.archive.lifecycle.mapper.ArDestroySupervisionMapper;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 实物档案销毁监销服务。
 *
 * <p>登记监销方案、监销人与销毁回执；回执齐备后才允许执行销毁，确保系统状态与实物销毁一致。</p>
 *
 * <p>回执登记后由调用方推进生命周期 {@code DISPOSING → DISPOSED}。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveSupervisionService {

    private static final Set<String> DESTROY_METHODS = Set.of("SHRED", "PULP", "ERASE");

    /**
     * 本机上传件在回执候选目录中的 fileId 取 archive_attachment.id 的负值。
     *
     * <p>sys_file 与 archive_attachment 各有独立自增序列，直接用正 ID 会撞号；负号让回执登记
     * 仅凭一个 Long 就能区分来源，同时保持「回执文件必须属于当前销毁申请关联案卷」的归属校验。</p>
     */
    private static final long LOCAL_FILE_ID_SIGN = -1L;

    private final ArDestroySupervisionMapper supervisionMapper;
    private final ArchiveDestroyApprovalMapper destroyMapper;
    private final ArchiveService archiveService;
    private final ArchiveAttachmentService attachmentService;
    private final AccountingSystemPort accounting;
    private final SysAdminService sysAdminService;
    private final ObjectMapper objectMapper;

    /** 登记监销方案（审批通过后、执行前）。 */
    @Transactional(rollbackFor = Exception.class)
    public Long plan(Long destroyId, List<Long> supervisorIds, String method,
                     String location, Integer plannedCount, String opinion) {
        requireApprovedDestroy(destroyId);
        if (supervisorIds == null || supervisorIds.size() < 2
                || supervisorIds.stream().anyMatch(id -> id == null || id <= 0)
                || supervisorIds.stream().distinct().count() < 2) {
            throw new BizException(ErrorCode.PARAM_INVALID, "实物销毁至少需 2 名不同的监销人");
        }
        sysAdminService.validateBusinessUsers(supervisorIds, "监销人");
        String normalizedMethod = method == null ? "" : method.trim().toUpperCase();
        if (!DESTROY_METHODS.contains(normalizedMethod)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁方式取值非法：" + method);
        }
        if (location == null || location.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁地点必填");
        }
        if (plannedCount == null || plannedCount <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "计划销毁件数必须大于 0");
        }
        ArDestroySupervision s = new ArDestroySupervision();
        s.setDestroyId(destroyId);
        s.setSupervisorIds(toJson(supervisorIds));
        s.setDestroyMethod(normalizedMethod);
        s.setDestroyLocation(location.trim());
        s.setPlannedCount(plannedCount);
        s.setSupervisionOpinion(opinion);
        supervisionMapper.insert(s);
        log.info("[监销] 销毁单 {} 登记 {} 名监销人", destroyId, supervisorIds.size());
        return s.getId();
    }

    /** 上传销毁回执（回执号 + 实销件数 + 回执文件ID）。 */
    @Transactional(rollbackFor = Exception.class)
    public void receipt(Long supervisionId, String receiptNo, Integer actualCount,
                        Long receiptFileId, String opinion) {
        ArDestroySupervision s = supervisionMapper.selectById(supervisionId);
        if (s == null) throw new BizException(ErrorCode.PARAM_INVALID, "监销记录不存在：" + supervisionId);
        ArchiveDestroyApproval approval = requireApprovedDestroy(s.getDestroyId());
        if (receiptNo == null || receiptNo.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁回执号必填");
        }
        if (actualCount == null || actualCount <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "实销件数必须大于 0");
        }
        if (s.getPlannedCount() != null && !s.getPlannedCount().equals(actualCount)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "实销件数(" + actualCount + ")与计划(" + s.getPlannedCount() + ")不符，请核验后重填");
        }
        // 负数 = 本机上传件（archive_attachment.id 取负），0 才是「未选择」
        if (receiptFileId == null || receiptFileId == 0L) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁回执文件必传");
        }
        if (!receiptFileCatalog(approval, false).containsKey(receiptFileId)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "回执文件不属于当前销毁申请关联的档案");
        }
        s.setReceiptNo(receiptNo.trim());
        s.setActualCount(actualCount);
        s.setReceiptFileId(receiptFileId);
        if (opinion != null && !opinion.isBlank()) s.setSupervisionOpinion(opinion);
        supervisionMapper.updateById(s);
        log.info("[监销] 记录 {} 回执 {} 已登记", supervisionId, receiptNo);
    }

    /** 回执是否齐备（执行销毁的前置条件）。 */
    public boolean isReceiptComplete(Long destroyId) {
        return receiptIssues(destroyId).isEmpty();
    }

    /**
     * 执行销毁前置缺项（业务可读、逐条）：空列表表示齐备。
     *
     * <p>只给“监销方案或回执未齐备”这种笼统结论，现场要人工翻四条记录才能判断缺哪项；
     * 这里把缺的字段直接列出来，供执行拦截提示与前端状态展示共用。</p>
     */
    public List<String> receiptIssues(Long destroyId) {
        List<ArDestroySupervision> rows = supervisionMapper.selectList(
                Wrappers.<ArDestroySupervision>lambdaQuery()
                        .eq(ArDestroySupervision::getDestroyId, destroyId)
                        .eq(ArDestroySupervision::getDelFlag, 0));
        if (rows.isEmpty()) {
            return List.of("监销方案（两名监销人、销毁方式与地点）");
        }
        Set<String> issues = new java.util.LinkedHashSet<>();
        for (ArDestroySupervision s : rows) {
            if (s.getReceiptNo() == null || s.getReceiptNo().isBlank()) {
                issues.add("回执号");
            }
            if (s.getActualCount() == null || s.getActualCount() <= 0) {
                issues.add("实销件数");
            }
            if (s.getReceiptFileId() == null || s.getReceiptFileId() == 0L) {
                issues.add("回执文件");
            }
            if (s.getPlannedCount() != null && s.getActualCount() != null
                    && !s.getPlannedCount().equals(s.getActualCount())) {
                issues.add("实销件数与计划（" + s.getPlannedCount() + " 件）一致");
            }
        }
        return List.copyOf(issues);
    }

    /** 按销毁单查监销记录。 */
    public List<ArDestroySupervision> listByDestroy(Long destroyId) {
        List<ArDestroySupervision> rows = supervisionMapper.selectList(Wrappers.<ArDestroySupervision>lambdaQuery()
                .eq(ArDestroySupervision::getDestroyId, destroyId)
                .orderByDesc(ArDestroySupervision::getId));
        Set<Long> userIds = new HashSet<>();
        Set<Long> fileIds = new HashSet<>();
        Map<Long, List<Long>> supervisorIdsByRow = new LinkedHashMap<>();
        for (ArDestroySupervision row : rows) {
            List<Long> ids = readSupervisorIds(row.getSupervisorIds());
            supervisorIdsByRow.put(row.getId(), ids);
            userIds.addAll(ids);
            if (row.getReceiptFileId() != null) fileIds.add(row.getReceiptFileId());
        }
        Map<Long, String> userNames = sysAdminService.displayNames(userIds);
        Set<Long> syncedFileIds = fileIds.stream().filter(id -> id > 0).collect(Collectors.toSet());
        Map<Long, SysFile> fileMetadata = fileMetadata(syncedFileIds, false);
        Map<Long, String> localFileNames = localFileNames(fileIds.stream()
                .filter(id -> id < 0).collect(Collectors.toSet()));
        for (ArDestroySupervision row : rows) {
            List<String> names = supervisorIdsByRow.get(row.getId()).stream()
                    .map(id -> userNames.getOrDefault(id, "人员信息待同步")).toList();
            row.setSupervisorNames(names.isEmpty() ? "监销人待同步" : String.join("、", names));
            if (row.getReceiptFileId() != null) {
                String fileName = row.getReceiptFileId() < 0
                        ? localFileNames.get(row.getReceiptFileId())
                        : fileName(fileMetadata.get(row.getReceiptFileId()));
                row.setReceiptFileName(fileName == null || fileName.isBlank() ? "回执文件已登记" : fileName);
            }
        }
        return rows;
    }

    public PageResult<Map<String, Object>> receiptFilesPage(Long destroyId, long pageNum,
                                                             long pageSize, String keyword,
                                                             List<Long> fileIds) {
        ArchiveDestroyApproval approval = requireDestroy(destroyId);
        String term = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        Set<Long> selectedFileIds = fileIds == null || fileIds.isEmpty()
                ? null : new HashSet<>(fileIds);
        List<Map<String, Object>> files = receiptFileCatalog(approval).values().stream()
                .filter(file -> selectedFileIds == null
                        || selectedFileIds.contains(longValue(file.get("fileId"))))
                .filter(file -> term.isEmpty() || String.valueOf(file.get("fileName"))
                        .toLowerCase(Locale.ROOT).contains(term))
                .sorted((left, right) -> {
                    int archiveOrder = String.valueOf(left.get("archiveNo"))
                            .compareTo(String.valueOf(right.get("archiveNo")));
                    if (archiveOrder != 0) return archiveOrder;
                    int seqOrder = Long.compare(longValue(left.get("seqNo")), longValue(right.get("seqNo")));
                    return seqOrder != 0 ? seqOrder : Long.compare(longValue(left.get("fileId")),
                            longValue(right.get("fileId")));
                })
                .toList();
        long pn = Math.max(1L, pageNum);
        long ps = Math.min(100L, Math.max(1L, pageSize));
        int from = (int) Math.min((pn - 1) * ps, files.size());
        int to = (int) Math.min(from + ps, files.size());
        return PageResult.of(files.subList(from, to), files.size(), pn, ps);
    }

    private ArchiveDestroyApproval requireDestroy(Long destroyId) {
        ArchiveDestroyApproval approval = destroyMapper.selectById(destroyId);
        if (approval == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁审批单不存在");
        }
        return approval;
    }

    private ArchiveDestroyApproval requireApprovedDestroy(Long destroyId) {
        ArchiveDestroyApproval approval = requireDestroy(destroyId);
        if (!"APPROVED".equals(approval.getApprovalStatus())
                || approval.getSecondApproverId() == null || approval.getDestroyedAt() != null) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "销毁审批单尚未完成双签或已执行，不能登记监销回执");
        }
        return approval;
    }

    private Map<Long, Map<String, Object>> receiptFileCatalog(ArchiveDestroyApproval approval) {
        return receiptFileCatalog(approval, true);
    }

    private Map<Long, Map<String, Object>> receiptFileCatalog(ArchiveDestroyApproval approval,
                                                               boolean includeMetadata) {
        List<Long> archiveIds;
        try {
            archiveIds = objectMapper.readValue(approval.getArchiveIds(), new TypeReference<List<Long>>() { });
        } catch (JsonProcessingException error) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "销毁申请关联档案读取失败");
        }
        Map<Long, Map<String, Object>> catalog = new LinkedHashMap<>();
        if (archiveIds == null) return catalog;
        for (Long archiveId : archiveIds) {
            if (archiveId == null) continue;
            var archive = archiveService.getById(archiveId);
            var items = archiveService.listVolumeItems(archiveId);
            Map<Long, Integer> seqByItem = new LinkedHashMap<>();
            for (var item : items) {
                if (item.getId() != null) seqByItem.put(item.getId(), item.getSeqNo());
                if (item.getFileIds() == null || item.getFileIds().isBlank()) continue;
                for (String rawId : item.getFileIds().split(",")) {
                    try {
                        long fileId = Long.parseLong(rawId.trim());
                        Map<String, Object> file = new LinkedHashMap<>();
                        file.put("fileId", fileId);
                        file.put("fileRef", String.valueOf(fileId));
                        file.put("fileSource", "SYNC");
                        file.put("fileName", "未命名附件");
                        file.put("fileSize", null);
                        file.put("fileMd5", null);
                        file.put("seqNo", item.getSeqNo());
                        file.put("archiveNo", archive.getArchiveNo());
                        file.put("archiveTitle", archive.getTitle());
                        catalog.put(fileId, file);
                    } catch (NumberFormatException ignored) {
                        // local:NN 由下面的 archive_attachment 清单接管，不再误记为无效标识
                        log.debug("[监销] 档案 {} 第 {} 件含非数字文件标识 {}",
                                archiveId, item.getSeqNo(), rawId.trim());
                    }
                }
            }
            // D-6：本机上传件的归属以 archive_attachment.archive_id 为准，
            // 不能只看 op_archive_item.file_ids 的数字投影（local:NN 会被跳过）。
            for (ArchiveAttachment attachment : attachmentService.listByArchive(archiveId)) {
                if (attachment.getId() == null || attachment.getId() <= 0) continue;
                long fileId = LOCAL_FILE_ID_SIGN * attachment.getId();
                Map<String, Object> file = new LinkedHashMap<>();
                file.put("fileId", fileId);
                file.put("fileRef", "local:" + attachment.getId());
                file.put("fileSource", "LOCAL");
                file.put("fileName", attachment.getFileName() == null || attachment.getFileName().isBlank()
                        ? "未命名附件" : attachment.getFileName());
                file.put("fileSize", attachment.getFileSize());
                file.put("fileMd5", attachment.getContentHash());
                Integer seq = attachment.getItemId() == null ? null : seqByItem.get(attachment.getItemId());
                file.put("seqNo", seq == null ? 0 : seq);
                file.put("archiveNo", archive.getArchiveNo());
                file.put("archiveTitle", archive.getTitle());
                catalog.put(fileId, file);
            }
        }
        if (!includeMetadata) return catalog;
        // 负号项已带本机元数据，只有正数项需要向会计系统查 sys_file。
        Set<Long> syncedIds = catalog.keySet().stream().filter(id -> id > 0).collect(Collectors.toSet());
        Map<Long, SysFile> metadata = fileMetadata(syncedIds, true);
        for (Map.Entry<Long, Map<String, Object>> entry : catalog.entrySet()) {
            SysFile file = metadata.get(entry.getKey());
            if (file != null) {
                if (file.getFileName() != null && !file.getFileName().isBlank()) {
                    entry.getValue().put("fileName", file.getFileName());
                }
                entry.getValue().put("fileSize", file.getFileSize());
                entry.getValue().put("fileMd5", file.getFileMd5());
            }
        }
        return catalog;
    }

    private Map<Long, SysFile> fileMetadata(Set<Long> fileIds, boolean strict) {
        if (fileIds.isEmpty()) return Map.of();
        try {
            List<SysFile> files = accounting.listFiles(TenantContext.getTenantId(), List.copyOf(fileIds));
            if (files == null) return Map.of();
            return files.stream().filter(file -> file.getId() != null)
                    .collect(Collectors.toMap(SysFile::getId, file -> file,
                            (left, right) -> left, LinkedHashMap::new));
        } catch (Exception error) {
            if (strict) throw new BizException(ErrorCode.SYSTEM_ERROR, "卷内文件清单读取失败，请稍后重试");
            log.warn("[监销] 回执文件名读取失败", error);
            return Map.of();
        }
    }

    private Map<Long, String> localFileNames(Set<Long> fileIds) {
        if (fileIds.isEmpty()) return Map.of();
        Map<Long, String> names = new LinkedHashMap<>();
        for (Long fileId : fileIds) {
            try {
                ArchiveAttachment attachment = attachmentService.getById(-fileId);
                names.put(fileId, attachment.getFileName());
            } catch (Exception error) {
                log.warn("[监销] 本机回执附件 {} 元数据读取失败", fileId);
            }
        }
        return names;
    }

    private String fileName(SysFile file) {
        return file == null ? null : file.getFileName();
    }

    private List<Long> readSupervisorIds(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<Long> ids = objectMapper.readValue(json, new TypeReference<List<Long>>() { });
            return ids == null ? List.of() : ids;
        } catch (JsonProcessingException error) {
            log.warn("[监销] 监销人清单解析失败", error);
            return List.of();
        }
    }

    private long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "监销人序列化失败");
        }
    }
}
