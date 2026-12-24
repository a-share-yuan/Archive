package com.fssc.archive.inventory.service;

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
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveLabelService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.inventory.entity.ArInventoryItem;
import com.fssc.archive.inventory.entity.ArInventoryTask;
import com.fssc.archive.inventory.mapper.ArInventoryItemMapper;
import com.fssc.archive.inventory.mapper.ArInventoryTaskMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 档案盘点服务。
 *
 * <p>按库位/盒创建任务时快照应盘卷；扫描支持二维码 token 与档案号，重复扫描幂等；
 * 结果分在架/错架/缺失/多出四类，第一版只读比对，不自动改账。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveInventoryService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** 秒为 0 时 {@code LocalDateTime.toString()} 会省略 ":00"，长度不足 19，不能按固定下标截取。 */
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ArInventoryTaskMapper taskMapper;
    private final ArInventoryItemMapper itemMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArArchiveBoxMapper boxMapper;
    private final ArShelfMapper shelfMapper;
    private final ArchiveLabelService labelService;
    private final ArchiveService archiveService;
    private final ShelfService shelfService;
    private final SysAdminService sysAdminService;

    // ==================== 任务 ====================

    /** 创建盘点任务并快照应盘卷。 */
    @Transactional(rollbackFor = Exception.class)
    public ArInventoryTask create(String scopeType, Long scopeId, String remark) {
        String type = scopeType == null ? "" : scopeType.trim().toUpperCase();
        if (!"SHELF".equals(type) && !"BOX".equals(type)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盘点范围只能是按库位或按盒");
        }
        if (scopeId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择盘点范围");
        }
        String scopeName;
        List<OpArchive> archives;
        if ("SHELF".equals(type)) {
            ArShelf shelf = shelfMapper.selectById(scopeId);
            if (shelf == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "库位不存在：" + scopeId);
            }
            scopeName = shelf.getShelfCode();
            List<Long> boxIds = boxMapper.selectList(new LambdaQueryWrapper<ArArchiveBox>()
                            .eq(ArArchiveBox::getShelfId, scopeId))
                    .stream().map(ArArchiveBox::getId).toList();
            if (boxIds.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "库位下没有档案盒，无法盘点：" + scopeName);
            }
            archives = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                    .in(OpArchive::getBoxId, boxIds)
                    .ne(OpArchive::getLifecycleStage, "DISPOSED")
                    .orderByAsc(OpArchive::getArchiveNo));
        } else {
            ArArchiveBox box = boxMapper.selectById(scopeId);
            if (box == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + scopeId);
            }
            scopeName = box.getBoxNo();
            archives = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                    .eq(OpArchive::getBoxId, scopeId)
                    .ne(OpArchive::getLifecycleStage, "DISPOSED")
                    .orderByAsc(OpArchive::getArchiveNo));
        }
        if (archives.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盘点范围内没有在架案卷，无法盘点：" + scopeName);
        }
        ArInventoryTask task = new ArInventoryTask();
        task.setTaskNo(nextTaskNo());
        task.setScopeType(type);
        task.setScopeId(scopeId);
        task.setScopeName(scopeName);
        task.setStatus("RUNNING");
        task.setExpectedCount(archives.size());
        task.setScannedCount(0);
        task.setPresentCount(0);
        task.setMisplacedCount(0);
        task.setMissingCount(archives.size());
        task.setExtraCount(0);
        task.setStartedBy(UserContext.get() == null ? null : UserContext.get().getUserId());
        task.setStartedAt(LocalDateTime.now());
        task.setRemark(remark);
        taskMapper.insert(task);

        shelfService.fillArchiveLocations(archives);
        for (OpArchive a : archives) {
            ArInventoryItem item = new ArInventoryItem();
            item.setTaskId(task.getId());
            item.setArchiveId(a.getId());
            item.setArchiveNo(a.getArchiveNo());
            item.setTitle(a.getTitle());
            item.setExpectedBoxId(a.getBoxId());
            item.setExpectedBoxNo(a.getBoxNo());
            item.setExpectedShelfCode(a.getShelfCode());
            item.setResult("MISSING");
            itemMapper.insert(item);
        }
        log.info("[盘点] 创建任务 {} 范围 {}={} 应盘 {} 卷", task.getTaskNo(), type, scopeName, archives.size());
        return task;
    }

    public PageResult<ArInventoryTask> page(long pageNum, long pageSize, String status) {
        LambdaQueryWrapper<ArInventoryTask> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(ArInventoryTask::getStatus, status);
        }
        qw.orderByDesc(ArInventoryTask::getId);
        Page<ArInventoryTask> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        taskMapper.selectPage(page, qw);
        List<ArInventoryTask> list = page.getRecords();
        Map<Long, String> names = sysAdminService.displayNames(list.stream()
                .map(ArInventoryTask::getStartedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
        for (ArInventoryTask task : list) {
            task.setStartedByName(task.getStartedBy() == null ? null : names.get(task.getStartedBy()));
        }
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    public ArInventoryTask detail(Long taskId) {
        ArInventoryTask task = requireTask(taskId);
        Map<Long, String> names = sysAdminService.displayNames(
                task.getStartedBy() == null ? List.of() : List.of(task.getStartedBy()));
        task.setStartedByName(names.get(task.getStartedBy()));
        return task;
    }

    public PageResult<ArInventoryItem> items(Long taskId, String result, long pageNum, long pageSize) {
        requireTask(taskId);
        LambdaQueryWrapper<ArInventoryItem> qw = new LambdaQueryWrapper<ArInventoryItem>()
                .eq(ArInventoryItem::getTaskId, taskId);
        if (result != null && !result.isBlank()) {
            qw.eq(ArInventoryItem::getResult, result);
        }
        qw.orderByAsc(ArInventoryItem::getId);
        Page<ArInventoryItem> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        itemMapper.selectPage(page, qw);
        List<ArInventoryItem> list = page.getRecords();
        Map<Long, String> names = sysAdminService.displayNames(list.stream()
                .map(ArInventoryItem::getOperatorId).filter(Objects::nonNull).collect(Collectors.toSet()));
        for (ArInventoryItem item : list) {
            item.setOperatorName(item.getOperatorId() == null ? null : names.get(item.getOperatorId()));
        }
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    // ==================== 扫描 ====================

    /** 扫描/手输盘点：返回本次判定结果与任务最新统计。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> scan(Long taskId, String code) {
        ArInventoryTask task = requireTask(taskId);
        if (!"RUNNING".equals(task.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盘点任务已结束，不能继续扫描");
        }
        if (code == null || code.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请扫描二维码或输入档案号");
        }
        OpArchive archive = resolveArchive(code.trim());
        if ("DISPOSED".equals(archive.getLifecycleStage())
                || "DISPOSED".equals(archive.getArchiveStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该卷已销毁，不能盘点：" + archive.getArchiveNo());
        }
        shelfService.fillArchiveLocations(List.of(archive));
        String actualShelf = archive.getShelfCode();

        ArInventoryItem item = itemMapper.selectOne(new LambdaQueryWrapper<ArInventoryItem>()
                .eq(ArInventoryItem::getTaskId, taskId)
                .eq(ArInventoryItem::getArchiveId, archive.getId()));
        if (item != null) {
            if (item.getScannedAt() != null) {
                return result(task, item.getResult(), "已盘点，无需重复扫描");
            }
            String result = Objects.equals(archive.getBoxId(), item.getExpectedBoxId()) ? "PRESENT" : "MISPLACED";
            int rows = itemMapper.update(null, new LambdaUpdateWrapper<ArInventoryItem>()
                    .eq(ArInventoryItem::getId, item.getId())
                    .isNull(ArInventoryItem::getScannedAt)
                    .set(ArInventoryItem::getResult, result)
                    .set(ArInventoryItem::getActualShelfCode, actualShelf)
                    .set(ArInventoryItem::getScannedAt, LocalDateTime.now())
                    .set(ArInventoryItem::getOperatorId, currentUserId()));
            if (rows == 0) {
                return result(refreshTask(taskId), result, "已盘点，无需重复扫描");
            }
            String message = "MISPLACED".equals(result)
                    ? "该卷不在期望盒位，已记为错架" : "盘点成功";
            return result(recalc(taskId), result, message);
        }

        // 不属于任务范围的卷：记为多出，保留原卷信息
        ArInventoryItem extra = new ArInventoryItem();
        extra.setTaskId(taskId);
        extra.setArchiveId(archive.getId());
        extra.setArchiveNo(archive.getArchiveNo());
        extra.setTitle(archive.getTitle());
        extra.setExpectedBoxId(null);
        extra.setExpectedBoxNo(null);
        extra.setExpectedShelfCode(null);
        extra.setActualShelfCode(actualShelf == null ? task.getScopeName() : actualShelf);
        extra.setResult("EXTRA");
        extra.setScannedAt(LocalDateTime.now());
        extra.setOperatorId(currentUserId());
        extra.setRemark("不属于本任务范围");
        itemMapper.insert(extra);
        return result(recalc(taskId), "EXTRA", "该卷不属于本库位/盒，已记为多出");
    }

    /** 结束任务：未扫描明细保持缺失，统计四类数量。 */
    @Transactional(rollbackFor = Exception.class)
    public ArInventoryTask finish(Long taskId) {
        ArInventoryTask task = requireTask(taskId);
        if (!"RUNNING".equals(task.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盘点任务已结束，请勿重复提交");
        }
        recalc(taskId);
        ArInventoryTask latest = requireTask(taskId);
        latest.setStatus("DONE");
        latest.setFinishedAt(LocalDateTime.now());
        taskMapper.updateById(latest);
        return latest;
    }

    /** 取消任务（必须填写原因）。 */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long taskId, String reason) {
        if (reason == null || reason.trim().length() < 3) {
            throw new BizException(ErrorCode.PARAM_INVALID, "取消盘点必须填写原因（至少 3 个字）");
        }
        ArInventoryTask task = requireTask(taskId);
        if (!"RUNNING".equals(task.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "只有进行中的盘点任务可以取消");
        }
        task.setStatus("CANCELLED");
        task.setFinishedAt(LocalDateTime.now());
        task.setRemark(reason.trim());
        taskMapper.updateById(task);
    }

    /** 导出盘点明细 CSV（UTF-8 BOM）。 */
    public byte[] exportCsv(Long taskId) {
        ArInventoryTask task = requireTask(taskId);
        List<ArInventoryItem> items = itemMapper.selectList(new LambdaQueryWrapper<ArInventoryItem>()
                .eq(ArInventoryItem::getTaskId, taskId)
                .orderByAsc(ArInventoryItem::getResult)
                .orderByAsc(ArInventoryItem::getId));
        Map<Long, String> names = sysAdminService.displayNames(items.stream()
                .map(ArInventoryItem::getOperatorId).filter(Objects::nonNull).collect(Collectors.toSet()));
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("盘点任务,").append(csv(task.getTaskNo())).append(",范围,").append(csv(task.getScopeName()))
                .append(",状态,").append(csv(task.getStatus())).append("\r\n");
        sb.append("序号,结果,档案号,题名,期望盒号,期望库位,实际库位,扫描时间,操作人,备注\r\n");
        int index = 1;
        for (ArInventoryItem item : items) {
            sb.append(index++).append(',')
                    .append(csv(resultLabel(item.getResult()))).append(',')
                    .append(csv(item.getArchiveNo())).append(',')
                    .append(csv(item.getTitle())).append(',')
                    .append(csv(item.getExpectedBoxNo())).append(',')
                    .append(csv(item.getExpectedShelfCode())).append(',')
                    .append(csv(item.getActualShelfCode())).append(',')
                    .append(csv(formatTime(item.getScannedAt()))).append(',')
                    .append(csv(item.getOperatorId() == null ? null : names.get(item.getOperatorId()))).append(',')
                    .append(csv(item.getRemark())).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ==================== 内部实现 ====================

    private OpArchive resolveArchive(String code) {
        if (code.contains(".") && code.length() > 30) {
            try {
                return labelService.resolveScan(code);
            } catch (Exception ignored) {
                // 非二维码时继续按档案号查找
            }
        }
        OpArchive archive = archiveMapper.selectOne(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveNo, code));
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "二维码无效或已过期");
        }
        return archiveService.getById(archive.getId());
    }

    private ArInventoryTask recalc(Long taskId) {
        ArInventoryTask task = requireTask(taskId);
        Map<String, Long> counts = new LinkedHashMap<>();
        List<Map<String, Object>> rows = itemMapper.selectMaps(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<ArInventoryItem>()
                .select("result AS r", "COUNT(*) AS c")
                .eq("task_id", taskId)
                .groupBy("result"));
        for (Map<String, Object> row : rows) {
            Object key = value(row, "r");
            Object value = value(row, "c");
            if (key != null) {
                counts.put(String.valueOf(key), value instanceof Number n ? n.longValue()
                        : Long.parseLong(String.valueOf(value)));
            }
        }
        long present = counts.getOrDefault("PRESENT", 0L);
        long misplaced = counts.getOrDefault("MISPLACED", 0L);
        long missing = counts.getOrDefault("MISSING", 0L);
        long extra = counts.getOrDefault("EXTRA", 0L);
        task.setPresentCount((int) present);
        task.setMisplacedCount((int) misplaced);
        task.setMissingCount((int) missing);
        task.setExtraCount((int) extra);
        task.setScannedCount((int) (present + misplaced + extra));
        taskMapper.updateById(task);
        return task;
    }

    private ArInventoryTask refreshTask(Long taskId) {
        return requireTask(taskId);
    }

    private Map<String, Object> result(ArInventoryTask task, String result, String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("result", result);
        out.put("message", message);
        out.put("task", task);
        return out;
    }

    private ArInventoryTask requireTask(Long taskId) {
        ArInventoryTask task = taskId == null ? null : taskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盘点任务不存在：" + taskId);
        }
        return task;
    }

    private String nextTaskNo() {
        String prefix = "PD-" + LocalDate.now().format(DAY) + "-";
        List<ArInventoryTask> rows = taskMapper.selectList(new LambdaQueryWrapper<ArInventoryTask>()
                .likeRight(ArInventoryTask::getTaskNo, prefix)
                .select(ArInventoryTask::getTaskNo));
        int max = 0;
        for (ArInventoryTask row : rows) {
            try {
                max = Math.max(max, Integer.parseInt(row.getTaskNo().substring(prefix.length())));
            } catch (RuntimeException ignored) {
                // 忽略非流水格式
            }
        }
        return prefix + String.format("%03d", max + 1);
    }

    private Long currentUserId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }

    private static Object value(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (key.equalsIgnoreCase(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String resultLabel(String result) {
        return switch (result == null ? "" : result) {
            case "PRESENT" -> "在架";
            case "MISPLACED" -> "错架";
            case "MISSING" -> "缺失";
            case "EXTRA" -> "多出";
            default -> result;
        };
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
}
