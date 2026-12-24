package com.fssc.archive.preservation.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveIntegrityService;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.preservation.entity.ArIntegrityInspection;
import com.fssc.archive.preservation.entity.ArIntegrityInspectionItem;
import com.fssc.archive.preservation.entity.ArPreservationCheck;
import com.fssc.archive.preservation.entity.ArPreservationTask;
import com.fssc.archive.preservation.mapper.ArIntegrityInspectionItemMapper;
import com.fssc.archive.preservation.mapper.ArIntegrityInspectionMapper;
import com.fssc.archive.preservation.mapper.ArPreservationCheckMapper;
import com.fssc.archive.preservation.mapper.ArPreservationTaskMapper;
import com.fssc.archive.security.service.ArchiveSecurityLevelService;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 长期保存与完整性巡检服务。
 *
 * <p>长期保存：对 30 年及以上保管期限的已归档卷做元数据/文件存在性/哈希登记/可读性/四性逐项检查，
 * 通过后回写 {@code op_archive.preservation_status=PRESERVED}，失败卷给出可核对的失败原因。
 * 完整性巡检：用 {@link ArchiveIntegrityService#snapshot} 重算快照并与基线哈希比对，差异单独报告。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchivePreservationService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** 秒为 0 时 {@code LocalDateTime.toString()} 会省略 ":00"，长度不足 19，不能按固定下标截取。 */
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ArPreservationTaskMapper taskMapper;
    private final ArPreservationCheckMapper checkMapper;
    private final ArIntegrityInspectionMapper inspectionMapper;
    private final ArIntegrityInspectionItemMapper inspectionItemMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArchiveAttachmentMapper attachmentMapper;
    private final ArchiveIntegrityService integrityService;
    private final ArchiveSecurityLevelService securityLevelService;
    private final SysAdminService sysAdminService;
    private final ObjectMapper objectMapper;

    // ==================== 长期保存 ====================

    /** 生成并立即执行长期保存检查（同步，结果可核对）。 */
    @Transactional(rollbackFor = Exception.class)
    public ArPreservationTask runPreservation(Integer year, List<Long> archiveIds, String remark) {
        List<OpArchive> archives = selectTargets(year, archiveIds);
        if (archives.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "没有符合条件的长期保存档案（保管期限需 ≥ 30 年）");
        }
        ArPreservationTask task = new ArPreservationTask();
        task.setTaskNo(nextNo("PR-", taskMapper.selectList(new LambdaQueryWrapper<ArPreservationTask>()
                .select(ArPreservationTask::getTaskNo)), ArPreservationTask::getTaskNo));
        task.setScopeYear(year);
        task.setStatus("RUNNING");
        task.setTotalCount(archives.size());
        task.setPassedCount(0);
        task.setFailedCount(0);
        task.setStartedBy(currentUserId());
        task.setStartedAt(LocalDateTime.now());
        task.setRemark(remark);
        taskMapper.insert(task);

        int passed = 0;
        for (OpArchive archive : archives) {
            List<Map<String, Object>> dimensions = new ArrayList<>();
            List<String> failures = new ArrayList<>();
            checkMetadata(archive, dimensions, failures);
            checkFiles(archive, dimensions, failures);
            checkFourNature(archive, dimensions, failures);
            String result = failures.isEmpty() ? "PASS" : "FAIL";
            if (failures.isEmpty()) {
                passed++;
            }
            ArPreservationCheck check = new ArPreservationCheck();
            check.setTaskId(task.getId());
            check.setArchiveId(archive.getId());
            check.setArchiveNo(archive.getArchiveNo());
            check.setTitle(archive.getTitle());
            check.setResult(result);
            check.setDimensionsJson(writeJson(dimensions));
            check.setFailReason(failures.isEmpty() ? null : String.join("；", failures));
            check.setCheckedAt(LocalDateTime.now());
            checkMapper.insert(check);

            archive.setPreservationStatus("PASS".equals(result) ? "PRESERVED" : "FAILED");
            archiveMapper.updateById(archive);
        }
        task.setPassedCount(passed);
        task.setFailedCount(archives.size() - passed);
        task.setStatus("DONE");
        task.setFinishedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        log.info("[长期保存] 任务 {} 完成：{} 卷，通过 {}，失败 {}", task.getTaskNo(),
                archives.size(), passed, archives.size() - passed);
        return task;
    }

    public PageResult<ArPreservationTask> pageTasks(long pageNum, long pageSize) {
        Page<ArPreservationTask> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        taskMapper.selectPage(page, new LambdaQueryWrapper<ArPreservationTask>()
                .orderByDesc(ArPreservationTask::getId));
        List<ArPreservationTask> rows = page.getRecords();
        Map<Long, String> names = sysAdminService.displayNames(rows.stream()
                .map(ArPreservationTask::getStartedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
        for (ArPreservationTask row : rows) {
            row.setStartedByName(row.getStartedBy() == null ? null : names.get(row.getStartedBy()));
        }
        return PageResult.of(rows, page.getTotal(), pageNum, pageSize);
    }

    public PageResult<ArPreservationCheck> pageChecks(Long taskId, String result, long pageNum, long pageSize) {
        LambdaQueryWrapper<ArPreservationCheck> qw = new LambdaQueryWrapper<ArPreservationCheck>()
                .eq(ArPreservationCheck::getTaskId, taskId);
        if (result != null && !result.isBlank()) {
            qw.eq(ArPreservationCheck::getResult, result);
        }
        qw.orderByAsc(ArPreservationCheck::getId);
        Page<ArPreservationCheck> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        checkMapper.selectPage(page, qw);
        return PageResult.of(page.getRecords(), page.getTotal(), pageNum, pageSize);
    }

    /** 长期保存报告 CSV。 */
    public byte[] preservationCsv(Long taskId) {
        ArPreservationTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "长期保存任务不存在：" + taskId);
        }
        List<ArPreservationCheck> rows = checkMapper.selectList(new LambdaQueryWrapper<ArPreservationCheck>()
                .eq(ArPreservationCheck::getTaskId, taskId)
                .orderByAsc(ArPreservationCheck::getResult)
                .orderByAsc(ArPreservationCheck::getId));
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("任务号,").append(csv(task.getTaskNo())).append(",总数,").append(task.getTotalCount())
                .append(",通过,").append(task.getPassedCount()).append(",失败,").append(task.getFailedCount()).append("\r\n");
        sb.append("序号,结果,档案号,题名,失败原因,检查时间\r\n");
        int index = 1;
        for (ArPreservationCheck row : rows) {
            sb.append(index++).append(',').append(csv(resultLabel(row.getResult()))).append(',')
                    .append(csv(row.getArchiveNo())).append(',').append(csv(row.getTitle())).append(',')
                    .append(csv(row.getFailReason())).append(',').append(csv(formatTime(row.getCheckedAt()))).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ==================== 完整性巡检 ====================

    /** 执行完整性巡检，{@code mode=INCREMENTAL} 时只检查上次巡检后新归档或从未巡检的卷。 */
    @Transactional(rollbackFor = Exception.class)
    public ArIntegrityInspection runInspection(String mode) {
        List<OpArchive> archives = selectTargets(null, null);
        if ("INCREMENTAL".equalsIgnoreCase(mode)) {
            List<ArIntegrityInspection> latestRows = inspectionMapper.selectList(
                    new LambdaQueryWrapper<ArIntegrityInspection>()
                            .eq(ArIntegrityInspection::getStatus, "DONE")
                            .orderByDesc(ArIntegrityInspection::getId));
            ArIntegrityInspection latest = latestRows.isEmpty() ? null : latestRows.getFirst();
            LocalDateTime threshold = latest == null || latest.getFinishedAt() == null
                    ? LocalDateTime.MIN : latest.getFinishedAt();
            archives = archives.stream()
                    .filter(a -> a.getLastIntegrityAt() == null
                            || (a.getArchivedAt() != null && a.getArchivedAt().isAfter(threshold)))
                    .toList();
        }
        ArIntegrityInspection task = new ArIntegrityInspection();
        task.setTaskNo(nextNo("IC-", inspectionMapper.selectList(new LambdaQueryWrapper<ArIntegrityInspection>()
                .select(ArIntegrityInspection::getTaskNo)), ArIntegrityInspection::getTaskNo));
        task.setStatus("RUNNING");
        task.setTotalCount(archives.size());
        task.setMatchedCount(0);
        task.setMismatchedCount(0);
        task.setStartedBy(currentUserId());
        task.setStartedAt(LocalDateTime.now());
        inspectionMapper.insert(task);

        int matched = 0;
        int mismatched = 0;
        for (OpArchive archive : archives) {
            String stored = archive.getIntegrityHash();
            String actual;
            String result;
            String detail;
            try {
                actual = integrityService.snapshot(archive);
            } catch (RuntimeException e) {
                actual = null;
            }
            if (stored == null || stored.isBlank()) {
                result = "MISMATCH";
                detail = "缺少完整性基线哈希，无法证明未被篡改";
                mismatched++;
            } else if (actual != null && integrityService.matches(archive, stored)) {
                result = "MATCH";
                detail = "哈希一致";
                matched++;
            } else {
                result = "MISMATCH";
                detail = "哈希与基线不一致，请立即核查文件与元数据";
                mismatched++;
            }
            ArIntegrityInspectionItem item = new ArIntegrityInspectionItem();
            item.setInspectionId(task.getId());
            item.setArchiveId(archive.getId());
            item.setArchiveNo(archive.getArchiveNo());
            item.setTitle(archive.getTitle());
            item.setResult(result);
            item.setStoredHash(stored);
            item.setActualHash(actual);
            item.setDetail(detail);
            item.setCheckedAt(LocalDateTime.now());
            inspectionItemMapper.insert(item);

            archive.setLastIntegrityAt(LocalDateTime.now());
            archiveMapper.updateById(archive);
        }
        task.setMatchedCount(matched);
        task.setMismatchedCount(mismatched);
        task.setStatus("DONE");
        task.setFinishedAt(LocalDateTime.now());
        inspectionMapper.updateById(task);
        log.info("[完整性巡检] 任务 {}：总数 {}，一致 {}，异常 {}", task.getTaskNo(),
                archives.size(), matched, mismatched);
        return task;
    }

    public PageResult<ArIntegrityInspection> pageInspections(long pageNum, long pageSize) {
        Page<ArIntegrityInspection> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        inspectionMapper.selectPage(page, new LambdaQueryWrapper<ArIntegrityInspection>()
                .orderByDesc(ArIntegrityInspection::getId));
        List<ArIntegrityInspection> rows = page.getRecords();
        Map<Long, String> names = sysAdminService.displayNames(rows.stream()
                .map(ArIntegrityInspection::getStartedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
        for (ArIntegrityInspection row : rows) {
            row.setStartedByName(row.getStartedBy() == null ? null : names.get(row.getStartedBy()));
        }
        return PageResult.of(rows, page.getTotal(), pageNum, pageSize);
    }

    public PageResult<ArIntegrityInspectionItem> pageInspectionItems(Long inspectionId, String result,
                                                                     long pageNum, long pageSize) {
        LambdaQueryWrapper<ArIntegrityInspectionItem> qw = new LambdaQueryWrapper<ArIntegrityInspectionItem>()
                .eq(ArIntegrityInspectionItem::getInspectionId, inspectionId);
        if (result != null && !result.isBlank()) {
            qw.eq(ArIntegrityInspectionItem::getResult, result);
        }
        qw.orderByAsc(ArIntegrityInspectionItem::getId);
        Page<ArIntegrityInspectionItem> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        inspectionItemMapper.selectPage(page, qw);
        return PageResult.of(page.getRecords(), page.getTotal(), pageNum, pageSize);
    }

    /** 完整性巡检报告 CSV。 */
    public byte[] inspectionCsv(Long inspectionId) {
        ArIntegrityInspection task = inspectionMapper.selectById(inspectionId);
        if (task == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "完整性巡检任务不存在：" + inspectionId);
        }
        List<ArIntegrityInspectionItem> rows = inspectionItemMapper.selectList(
                new LambdaQueryWrapper<ArIntegrityInspectionItem>()
                        .eq(ArIntegrityInspectionItem::getInspectionId, inspectionId)
                        .orderByAsc(ArIntegrityInspectionItem::getResult)
                        .orderByAsc(ArIntegrityInspectionItem::getId));
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("任务号,").append(csv(task.getTaskNo())).append(",总数,").append(task.getTotalCount())
                .append(",一致,").append(task.getMatchedCount()).append(",异常,").append(task.getMismatchedCount()).append("\r\n");
        sb.append("序号,结果,档案号,题名,基线哈希,实际哈希,说明,检查时间\r\n");
        int index = 1;
        for (ArIntegrityInspectionItem row : rows) {
            sb.append(index++).append(',').append(csv(itemResultLabel(row.getResult()))).append(',')
                    .append(csv(row.getArchiveNo())).append(',').append(csv(row.getTitle())).append(',')
                    .append(csv(row.getStoredHash())).append(',').append(csv(row.getActualHash())).append(',')
                    .append(csv(row.getDetail())).append(',').append(csv(formatTime(row.getCheckedAt()))).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ==================== 内部实现 ====================

    private List<OpArchive> selectTargets(Integer year, List<Long> archiveIds) {
        LambdaQueryWrapper<OpArchive> qw = new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                .ne(OpArchive::getLifecycleStage, "DISPOSED")
                .orderByAsc(OpArchive::getArchiveNo);
        if (year != null) {
            qw.eq(OpArchive::getArchiveYear, year);
        }
        if (archiveIds != null && !archiveIds.isEmpty()) {
            qw.in(OpArchive::getId, archiveIds);
        } else {
            qw.ge(OpArchive::getRetentionYears, 30);
        }
        securityLevelService.applyReadableScope(qw, OpArchive::getSecurityLevel);
        return archiveMapper.selectList(qw);
    }

    private void checkMetadata(OpArchive archive, List<Map<String, Object>> dimensions, List<String> failures) {
        boolean ok = notBlank(archive.getArchiveNo()) && notBlank(archive.getTitle())
                && archive.getArchiveYear() != null && notBlank(archive.getArchiveType());
        dimensions.add(dimension("元数据完整性", ok, ok ? "必备著录项齐全" : "缺少档案号/题名/年度/类型"));
        if (!ok) failures.add("元数据不完整");
    }

    private void checkFiles(OpArchive archive, List<Map<String, Object>> dimensions, List<String> failures) {
        List<ArchiveAttachment> attachments = attachmentMapper.selectList(
                new LambdaQueryWrapper<ArchiveAttachment>().eq(ArchiveAttachment::getArchiveId, archive.getId()));
        if (!"ELECTRONIC".equals(archive.getCarrierType()) && !"BOTH".equals(archive.getCarrierType())) {
            dimensions.add(dimension("电子文件可读性", true, "纸质载体，跳过电子文件检查"));
            dimensions.add(dimension("哈希登记", true, "纸质载体，跳过哈希检查"));
            return;
        }
        boolean hasFile = !attachments.isEmpty();
        boolean stored = attachments.stream().allMatch(a -> notBlank(a.getFileUrl()) && a.getFileSize() != null && a.getFileSize() > 0);
        boolean hashed = attachments.stream().allMatch(a -> notBlank(a.getContentHash()));
        dimensions.add(dimension("电子文件可读性", hasFile && stored, hasFile ? (stored ? "附件地址与大小有效" : "存在附件地址或大小缺失") : "未挂接电子文件"));
        dimensions.add(dimension("哈希登记", hashed, hashed ? "全部附件已登记哈希" : "存在未登记哈希的附件"));
        if (!hasFile) failures.add("未挂接电子文件");
        else if (!stored) failures.add("电子文件地址/大小缺失");
        if (!hashed) failures.add("附件哈希未登记");
    }

    private void checkFourNature(OpArchive archive, List<Map<String, Object>> dimensions, List<String> failures) {
        String status = archive.getIntegrityStatus();
        boolean ok = status == null || !("FAIL".equalsIgnoreCase(status) || "MISMATCH".equalsIgnoreCase(status));
        dimensions.add(dimension("四性检测", ok, status == null ? "未检测，按通过处理" : status));
        if (!ok) failures.add("四性检测未通过");
    }

    private Map<String, Object> dimension(String name, boolean pass, String detail) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("result", pass ? "PASS" : "FAIL");
        map.put("detail", detail);
        return map;
    }

    private <T> String nextNo(String prefix, List<T> rows, java.util.function.Function<T, String> getter) {
        String day = LocalDate.now().format(DAY);
        String base = prefix + day + "-";
        int max = 0;
        for (T row : rows) {
            String no = getter.apply(row);
            if (no != null && no.startsWith(base)) {
                try {
                    max = Math.max(max, Integer.parseInt(no.substring(base.length())));
                } catch (NumberFormatException ignored) {
                    // 忽略非流水格式
                }
            }
        }
        return base + String.format("%03d", max + 1);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException e) {
            return "[]";
        }
    }

    private Long currentUserId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String csv(String value) {
        String text = value == null ? "" : value;
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    private static String formatTime(LocalDateTime time) {
        return time == null ? "" : time.format(CSV_TIME);
    }

    private static String resultLabel(String result) {
        return "PASS".equals(result) ? "通过" : "失败";
    }

    private static String itemResultLabel(String result) {
        return switch (result == null ? "" : result) {
            case "MATCH" -> "一致";
            case "MISMATCH" -> "异常";
            default -> result;
        };
    }
}
