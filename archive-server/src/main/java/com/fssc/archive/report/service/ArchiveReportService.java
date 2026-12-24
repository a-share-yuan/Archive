package com.fssc.archive.report.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.ArchiveDestroyApproval;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.ArchiveDestroyApprovalMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArDestroySupervision;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.mapper.ArDestroySupervisionMapper;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.report.entity.ArReportFile;
import com.fssc.archive.report.mapper.ArReportFileMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 报表与清册服务。
 *
 * <p>按标准字段生成移交/保管/销毁三类清册与年度统计报表，CSV 落盘并留痕，
 * 支持下载校验与重复生成（新编号，旧文件保留）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveReportService {

    public static final String TRANSFER_LIST = "TRANSFER_LIST";
    public static final String HOLDING_LIST = "HOLDING_LIST";
    public static final String DESTROY_LIST = "DESTROY_LIST";
    public static final String ANNUAL = "ANNUAL";

    private static final String CHARSET_BOM = "\uFEFF";
    /** 秒为 0 时 {@code LocalDateTime.toString()} 会省略 ":00"，长度不足 19，不能按固定下标截取。 */
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Map<String, String> TYPE_LABELS = Map.of(
            "BILL", "单据", "VOUCHER", "凭证", "EXPENSE", "报销凭证", "PAYMENT", "付款凭证",
            "CONTRACT", "合同", "INVOICE", "发票", "REPORT", "报表", "LEDGER", "会计账簿", "OTHER", "其他");

    private final ArReportFileMapper reportMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper archiveItemMapper;
    private final ArchiveDestroyApprovalMapper destroyApprovalMapper;
    private final ArDestroySupervisionMapper supervisionMapper;
    private final ArHandoverMapper handoverMapper;
    private final ArArchiveBoxMapper boxMapper;
    private final ArShelfMapper shelfMapper;
    private final ArchiveAccessLogMapper accessLogMapper;
    private final ShelfService shelfService;
    private final SysAdminService sysAdminService;
    private final ObjectMapper objectMapper;

    @Value("${archive.report.dir:./data/reports}")
    private String reportDir;

    // ==================== 清册生成 ====================

    /** 移交清册：条件为交接日期区间（必填）与交出/接收方。 */
    @Transactional(rollbackFor = Exception.class)
    public ArReportFile generateTransferList(LocalDate from, LocalDate to,
                                             String fromParty, String toParty, String status) {
        if (from == null || to == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择交接日期区间");
        }
        if (from.isAfter(to)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始日期不能晚于结束日期");
        }
        LambdaQueryWrapper<ArHandover> qw = new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getAction, "TRANSFER")
                .ge(ArHandover::getActualAt, from.atStartOfDay())
                .le(ArHandover::getActualAt, to.atTime(23, 59, 59))
                .orderByAsc(ArHandover::getActualAt);
        if (status != null && !status.isBlank()) {
            qw.eq(ArHandover::getStatus, status);
        }
        if (fromParty != null && !fromParty.isBlank()) {
            qw.like(ArHandover::getFromParty, fromParty.trim());
        }
        if (toParty != null && !toParty.isBlank()) {
            qw.like(ArHandover::getToParty, toParty.trim());
        }
        List<ArHandover> handovers = handoverMapper.selectList(qw);

        Map<Long, OpArchive> archives = loadArchives(handovers.stream()
                .map(ArHandover::getArchiveId).filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        Map<Long, int[]> itemStats = itemStats(archives.keySet());
        Map<Long, String> operatorNames = sysAdminService.displayNames(handovers.stream()
                .map(ArHandover::getOperatorId).filter(java.util.Objects::nonNull).collect(Collectors.toSet()));

        List<String[]> rows = new ArrayList<>();
        int totalItems = 0;
        for (int i = 0; i < handovers.size(); i++) {
            ArHandover h = handovers.get(i);
            OpArchive a = archives.get(h.getArchiveId());
            int[] stat = a == null ? new int[] {0, 0} : itemStats.getOrDefault(a.getId(), new int[] {0, 0});
            totalItems += stat[0];
            rows.add(new String[] {
                    String.valueOf(i + 1),
                    h.getHandoverNo(),
                    a == null ? null : a.getArchiveNo(),
                    a == null ? null : a.getTitle(),
                    a == null || a.getArchiveYear() == null ? null : String.valueOf(a.getArchiveYear()),
                    a == null ? null : typeLabel(a.getArchiveType()),
                    a == null ? null : carrierLabel(a.getCarrierType()),
                    String.valueOf(stat[0]),
                    String.valueOf(stat[1]),
                    a == null || a.getRetentionYears() == null ? null : a.getRetentionYears() + "年",
                    a == null ? null : a.getBoxNo(),
                    a == null ? null : a.getShelfCode(),
                    h.getFromParty(),
                    h.getToParty(),
                    h.getOperatorId() == null ? null : operatorNames.get(h.getOperatorId()),
                    formatTime(h.getActualAt()),
                    h.getRemark()
            });
        }
        List<String[]> footer = new ArrayList<>();
        footer.add(new String[] {"合计", handovers.size() + " 卷", totalItems + " 件", "",
                "制表人：" + displayName(), "制表日期：" + LocalDate.now(), "", "", "", "", "", "", "",
                "移交方签字：", "接收方签字：", "", ""});

        String title = "移交清册（" + from + " 至 " + to + "）";
        String reportNo = nextReportNo(TRANSFER_LIST, "YC-" + from.toString().replace("-", "") + "-", 3);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("from", from.toString());
        params.put("to", to.toString());
        params.put("fromParty", fromParty);
        params.put("toParty", toParty);
        params.put("status", status);
        return persist(TRANSFER_LIST, reportNo, title, params,
                transferHeaders(), rows, footer, 17);
    }

    /** 保管清册：年度必填，可按类型与保管期限收窄。 */
    @Transactional(rollbackFor = Exception.class)
    public ArReportFile generateHoldingList(Integer year, String archiveType, Integer retentionYears) {
        if (year == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择保管清册年度");
        }
        LambdaQueryWrapper<OpArchive> qw = new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveYear, year)
                .and(w -> w.in(OpArchive::getLifecycleStage, "SHELVED", "IN_USE")
                        .or().eq(OpArchive::getArchiveStatus, "ARCHIVED"))
                .orderByAsc(OpArchive::getArchiveNo);
        if (archiveType != null && !archiveType.isBlank()) {
            qw.eq(OpArchive::getArchiveType, archiveType);
        }
        if (retentionYears != null) {
            qw.eq(OpArchive::getRetentionYears, retentionYears);
        }
        List<OpArchive> archives = archiveMapper.selectList(qw);
        shelfService.fillArchiveLocations(archives);
        Map<Long, int[]> stats = itemStats(archives.stream().map(OpArchive::getId).collect(Collectors.toSet()));

        List<String[]> rows = new ArrayList<>();
        Map<String, Integer> byRetention = new LinkedHashMap<>();
        int totalItems = 0;
        for (int i = 0; i < archives.size(); i++) {
            OpArchive a = archives.get(i);
            int[] stat = stats.getOrDefault(a.getId(), new int[] {0, 0});
            totalItems += stat[0];
            String retention = a.getRetentionYears() == null ? "未设置" : a.getRetentionYears() + "年";
            byRetention.merge(retention, 1, Integer::sum);
            rows.add(new String[] {
                    String.valueOf(i + 1),
                    a.getArchiveNo(),
                    a.getTitle(),
                    (a.getArchiveYear() == null ? "" : a.getArchiveYear()) + " / " + (a.getArchivePeriod() == null ? "—" : a.getArchivePeriod()),
                    typeLabel(a.getArchiveType()),
                    carrierLabel(a.getCarrierType()),
                    String.valueOf(stat[0]),
                    String.valueOf(stat[1]),
                    retention,
                    a.getDestroyDate() == null ? null : a.getDestroyDate().toString(),
                    a.getBoxNo(),
                    a.getShelfCode(),
                    "IN_USE".equals(a.getLifecycleStage()) ? "借出中" : "在架"
            });
        }
        List<String[]> footer = new ArrayList<>();
        StringBuilder retentionSummary = new StringBuilder("按期限小计：");
        byRetention.forEach((k, v) -> retentionSummary.append(k).append(" ").append(v).append(" 卷；"));
        footer.add(new String[] {"合计", archives.size() + " 卷", totalItems + " 件", retentionSummary.toString(),
                "制表人：" + displayName(), "制表日期：" + LocalDate.now(), "", "", "", "", "", "", ""});

        String title = "保管清册（" + year + " 年度）";
        String reportNo = nextReportNo(HOLDING_LIST, "BG-" + year + "-", 3);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("year", year);
        params.put("archiveType", archiveType);
        params.put("retentionYears", retentionYears);
        return persist(HOLDING_LIST, reportNo, title, params,
                holdingHeaders(), rows, footer, 13);
    }

    /** 销毁清册：按销毁批次生成，带出双签、监销、回执信息。 */
    @Transactional(rollbackFor = Exception.class)
    public ArReportFile generateDestroyList(String destroyCode) {
        if (destroyCode == null || destroyCode.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择销毁批次");
        }
        ArchiveDestroyApproval approval = destroyApprovalMapper.selectOne(
                new LambdaQueryWrapper<ArchiveDestroyApproval>()
                        .eq(ArchiveDestroyApproval::getDestroyCode, destroyCode.trim()));
        if (approval == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁批次不存在：" + destroyCode);
        }
        List<Long> archiveIds = parseIds(approval.getArchiveIds());
        Map<Long, OpArchive> archives = loadArchives(new HashSet<>(archiveIds));
        List<ArDestroySupervision> supervisions = supervisionMapper.selectList(
                new LambdaQueryWrapper<ArDestroySupervision>()
                        .eq(ArDestroySupervision::getDestroyId, approval.getId())
                        .orderByDesc(ArDestroySupervision::getId));
        ArDestroySupervision supervision = supervisions.isEmpty() ? null : supervisions.getFirst();
        Set<Long> userIds = new HashSet<>();
        userIds.add(approval.getApplicantId());
        userIds.add(approval.getApproverId());
        userIds.add(approval.getSecondApproverId());
        List<Long> supervisorIds = supervision == null ? List.of() : parseIds(supervision.getSupervisorIds());
        userIds.addAll(supervisorIds);
        Map<Long, String> names = sysAdminService.displayNames(userIds);
        Map<Long, int[]> stats = itemStats(archives.keySet());

        List<String[]> rows = new ArrayList<>();
        int totalItems = 0;
        for (int i = 0; i < archiveIds.size(); i++) {
            OpArchive a = archives.get(archiveIds.get(i));
            if (a == null) {
                continue;
            }
            int[] stat = stats.getOrDefault(a.getId(), new int[] {0, 0});
            totalItems += stat[0];
            rows.add(new String[] {
                    String.valueOf(rows.size() + 1),
                    approval.getDestroyCode(),
                    a.getArchiveNo(),
                    a.getTitle(),
                    a.getArchiveYear() == null ? null : String.valueOf(a.getArchiveYear()),
                    typeLabel(a.getArchiveType()),
                    String.valueOf(stat[0]),
                    a.getRetentionYears() == null ? null : a.getRetentionYears() + "年",
                    a.getDestroyDate() == null ? null : a.getDestroyDate().toString(),
                    approval.getDestroyReason(),
                    nameOf(names, approval.getApplicantId()),
                    nameOf(names, approval.getApproverId()),
                    nameOf(names, approval.getSecondApproverId()),
                    formatTime(approval.getSecondApprovedAt() != null
                            ? approval.getSecondApprovedAt() : approval.getApprovedAt()),
                    formatTime(approval.getDestroyedAt()),
                    supervision == null ? null : supervision.getDestroyMethod(),
                    supervision == null ? null : supervision.getDestroyLocation(),
                    supervisorNames(names, supervisorIds),
                    supervision == null || supervision.getReceiptNo() == null
                            ? "待补" : supervision.getReceiptNo()
            });
        }
        List<String[]> footer = new ArrayList<>();
        footer.add(new String[] {"合计", rows.size() + " 卷", totalItems + " 件", "",
                "监销人签字：", supervisorNames(names, supervisorIds), "制表日期：" + LocalDate.now(),
                "", "", "", "", "", "", "", "", "", "", "", ""});

        String title = "销毁清册（" + destroyCode + "）";
        String reportNo = uniqueReportNo("XH-" + destroyCode.trim());
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("destroyCode", destroyCode);
        return persist(DESTROY_LIST, reportNo, title, params,
                destroyHeaders(), rows, footer, 19);
    }

    // ==================== 查询与下载 ====================

    public PageResult<ArReportFile> page(long pageNum, long pageSize, String reportType,
                                         LocalDate from, LocalDate to) {
        LambdaQueryWrapper<ArReportFile> qw = new LambdaQueryWrapper<>();
        if (reportType != null && !reportType.isBlank()) {
            qw.eq(ArReportFile::getReportType, reportType);
        }
        if (from != null) {
            qw.ge(ArReportFile::getGeneratedAt, from.atStartOfDay());
        }
        if (to != null) {
            qw.le(ArReportFile::getGeneratedAt, to.atTime(23, 59, 59));
        }
        qw.orderByDesc(ArReportFile::getId);
        Page<ArReportFile> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        reportMapper.selectPage(page, qw);
        List<ArReportFile> list = page.getRecords();
        Map<Long, String> names = sysAdminService.displayNames(list.stream()
                .map(ArReportFile::getGeneratedBy).filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        for (ArReportFile file : list) {
            file.setGeneratedByName(file.getGeneratedBy() == null ? null : names.get(file.getGeneratedBy()));
            file.setDownloadUrl("/api/tenant/archive/reports/" + file.getId() + "/download");
        }
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    /** 解析下载文件并校验哈希；文件丢失或哈希不一致抛出可读异常。 */
    public DownloadResource resolveDownload(Long id) {
        ArReportFile file = reportMapper.selectById(id);
        if (file == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "清册记录不存在：" + id);
        }
        if (file.getFilePath() == null || file.getFilePath().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该清册没有可下载文件，请重新生成");
        }
        Path path = Paths.get(file.getFilePath());
        if (!Files.exists(path)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件已过期或已被清理，请重新生成");
        }
        try {
            String actual = sha256(Files.readAllBytes(path));
            if (file.getFileHash() != null && !file.getFileHash().equalsIgnoreCase(actual)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "文件哈希不一致，请重新生成后再下载");
            }
        } catch (IOException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "清册文件读取失败，请重新生成");
        }
        String fileName = file.getFileName() == null ? file.getReportNo() + ".csv" : file.getFileName();
        return new DownloadResource(path, fileName);
    }

    // ==================== 年度报表 ====================

    /** 年度统计指标（JSON），口径与看板保持可核对。 */
    public Map<String, Object> annual(int year) {
        LocalDateTime from = LocalDate.of(year, 1, 1).atStartOfDay();
        LocalDateTime to = LocalDate.of(year, 12, 31).atTime(23, 59, 59);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("year", year);
        out.put("totalArchived", countArchived(from, to));
        out.put("newVolumes", archiveMapper.selectCount(new LambdaQueryWrapper<OpArchive>()
                .ge(OpArchive::getCreateTime, from).le(OpArchive::getCreateTime, to)));
        out.put("newItems", archiveItemMapper.selectCount(new LambdaQueryWrapper<OpArchiveItem>()
                .ge(OpArchiveItem::getCreateTime, from).le(OpArchiveItem::getCreateTime, to)));
        out.put("byType", groupArchives("archive_type", from, to));
        out.put("byCarrier", groupArchives("carrier_type", from, to));
        out.put("byRetention", groupArchives("retention_years", from, to));
        out.put("accessCount", accessLogMapper.selectCount(new LambdaQueryWrapper<ArchiveAccessLog>()
                .ge(ArchiveAccessLog::getCreateTime, from).le(ArchiveAccessLog::getCreateTime, to)));
        out.put("borrowCount", handoverMapper.selectCount(new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getAction, "BORROW")
                .ge(ArHandover::getCreateTime, from).le(ArHandover::getCreateTime, to)));
        out.put("overdueCount", handoverMapper.selectCount(new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getAction, "BORROW")
                .eq(ArHandover::getStatus, "OVERDUE")));
        out.put("destroyedVolumes", destroyedVolumes(from, to));
        long boxVolumes = 0;
        for (ArArchiveBox box : boxMapper.selectList(new LambdaQueryWrapper<>())) {
            boxVolumes += box.getVolumeCount() == null ? 0 : box.getVolumeCount();
        }
        long shelfCapacity = 0;
        for (ArShelf shelf : shelfMapper.selectList(new LambdaQueryWrapper<>())) {
            shelfCapacity += shelf.getCapacity() == null ? 0 : shelf.getCapacity();
        }
        out.put("shelfBoxVolumes", boxVolumes);
        out.put("shelfCapacity", shelfCapacity);
        out.put("avgArchiveDays", averageArchiveDays(from, to));
        return out;
    }

    /** 年度报表导出为 CSV 并留痕。 */
    @Transactional(rollbackFor = Exception.class)
    public ArReportFile exportAnnual(int year) {
        Map<String, Object> data = annual(year);
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"归档总数（卷）", String.valueOf(data.get("totalArchived"))});
        rows.add(new String[] {"新增卷数", String.valueOf(data.get("newVolumes"))});
        rows.add(new String[] {"新增件数", String.valueOf(data.get("newItems"))});
        rows.add(new String[] {"利用次数", String.valueOf(data.get("accessCount"))});
        rows.add(new String[] {"借阅次数", String.valueOf(data.get("borrowCount"))});
        rows.add(new String[] {"逾期次数", String.valueOf(data.get("overdueCount"))});
        rows.add(new String[] {"销毁卷数", String.valueOf(data.get("destroyedVolumes"))});
        rows.add(new String[] {"库位占用（盒内卷数）", String.valueOf(data.get("shelfBoxVolumes"))});
        rows.add(new String[] {"库位容量（盒）", String.valueOf(data.get("shelfCapacity"))});
        rows.add(new String[] {"平均归档时长（天）", String.valueOf(data.get("avgArchiveDays"))});
        appendGroup(rows, "按档案类型", data.get("byType"));
        appendGroup(rows, "按载体", data.get("byCarrier"));
        appendGroup(rows, "按保管期限", data.get("byRetention"));

        String reportNo = nextReportNo(ANNUAL, "NB-" + year + "-", 3);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("year", year);
        return persist(ANNUAL, reportNo, year + " 年度档案统计报表", params,
                new String[] {"指标", "数值"}, rows, List.of(), 2);
    }

    // ==================== 内部实现 ====================

    private ArReportFile persist(String type, String reportNo, String title, Map<String, Object> params,
                                 String[] headers, List<String[]> rows, List<String[]> footer, int columns) {
        String csv = toCsv(headers, rows, footer, columns);
        byte[] bytes = (CHARSET_BOM + csv).getBytes(StandardCharsets.UTF_8);
        try {
            Path dir = Paths.get(reportDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            String fileName = reportNo + ".csv";
            Path path = dir.resolve(fileName);
            Files.write(path, bytes);

            ArReportFile file = new ArReportFile();
            file.setReportType(type);
            file.setReportNo(reportNo);
            file.setTitle(title);
            file.setParamsJson(objectMapper.writeValueAsString(params));
            file.setRowCount(rows.size());
            file.setFileName(fileName);
            file.setFilePath(path.toString());
            file.setFileHash(sha256(bytes));
            file.setFormat("CSV");
            file.setGeneratedBy(UserContext.get() == null ? null : UserContext.get().getUserId());
            file.setGeneratedAt(LocalDateTime.now());
            try {
                reportMapper.insert(file);
            } catch (DuplicateKeyException e) {
                // 并发下流水号撞车：换一个号重试一次
                file.setReportNo(nextReportNo(type, prefixOf(reportNo), 3));
                reportMapper.insert(file);
            }
            file.setDownloadUrl("/api/tenant/archive/reports/" + file.getId() + "/download");
            return file;
        } catch (IOException e) {
            log.error("[报表] 写入清册文件失败 type={} no={}", type, reportNo, e);
            throw new BizException(ErrorCode.SYSTEM_ERROR, "清册文件写入失败：" + e.getMessage());
        }
    }

    private String prefixOf(String reportNo) {
        int idx = reportNo.lastIndexOf('-');
        return idx < 0 ? reportNo + "-" : reportNo.substring(0, idx + 1);
    }

    /** 流水号：按租户 + 类型 + 前缀取最大值 +1；并发冲突由唯一键兜底。 */
    private String nextReportNo(String type, String prefix, int width) {
        List<ArReportFile> rows = reportMapper.selectList(new LambdaQueryWrapper<ArReportFile>()
                .eq(ArReportFile::getReportType, type)
                .likeRight(ArReportFile::getReportNo, prefix)
                .select(ArReportFile::getReportNo));
        int max = 0;
        for (ArReportFile row : rows) {
            String no = row.getReportNo();
            String tail = no == null ? "" : no.substring(no.lastIndexOf('-') + 1);
            try {
                max = Math.max(max, Integer.parseInt(tail));
            } catch (NumberFormatException ignored) {
                // 非流水段（例如销毁批次号自带后缀）不参与取号
            }
        }
        return prefix + String.format("%0" + width + "d", max + 1);
    }

    private String uniqueReportNo(String base) {
        String candidate = base;
        int seq = 2;
        while (reportMapper.selectCount(new LambdaQueryWrapper<ArReportFile>()
                .eq(ArReportFile::getReportNo, candidate)) > 0) {
            candidate = base + "-" + seq++;
        }
        return candidate;
    }

    private Map<Long, OpArchive> loadArchives(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        List<OpArchive> list = archiveMapper.selectBatchIds(ids);
        shelfService.fillArchiveLocations(list);
        return list.stream().collect(Collectors.toMap(OpArchive::getId, a -> a, (l, r) -> l, LinkedHashMap::new));
    }

    /** 每卷件数与页数合计：{件数, 页数}。 */
    private Map<Long, int[]> itemStats(Set<Long> archiveIds) {
        Map<Long, int[]> out = new HashMap<>();
        if (archiveIds == null || archiveIds.isEmpty()) {
            return out;
        }
        QueryWrapper<OpArchiveItem> qw = new QueryWrapper<>();
        qw.select("archive_id AS aid", "COUNT(*) AS cnt", "COALESCE(SUM(page_count),0) AS pages")
                .in("archive_id", archiveIds)
                .groupBy("archive_id");
        for (Map<String, Object> row : archiveItemMapper.selectMaps(qw)) {
            Object aid = valueOf(row, "aid");
            if (aid == null) {
                continue;
            }
            out.put(Long.valueOf(String.valueOf(aid)),
                    new int[] {toInt(valueOf(row, "cnt")), toInt(valueOf(row, "pages"))});
        }
        return out;
    }

    private long countArchived(LocalDateTime from, LocalDateTime to) {
        return archiveMapper.selectCount(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                .ge(OpArchive::getArchivedAt, from)
                .le(OpArchive::getArchivedAt, to));
    }

    private List<Map<String, Object>> groupArchives(String column, LocalDateTime from, LocalDateTime to) {
        QueryWrapper<OpArchive> qw = new QueryWrapper<>();
        qw.select(column + " AS k", "COUNT(*) AS v")
                .eq("archive_status", "ARCHIVED")
                .ge("archived_at", from)
                .le("archived_at", to)
                .groupBy(column)
                .orderByDesc("v");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : archiveMapper.selectMaps(qw)) {
            Object key = valueOf(row, "k");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key == null ? "未设置" : String.valueOf(key));
            item.put("value", toInt(valueOf(row, "v")));
            out.add(item);
        }
        return out;
    }

    private long destroyedVolumes(LocalDateTime from, LocalDateTime to) {
        long total = 0;
        List<ArchiveDestroyApproval> approvals = destroyApprovalMapper.selectList(
                new LambdaQueryWrapper<ArchiveDestroyApproval>()
                        .isNotNull(ArchiveDestroyApproval::getDestroyedAt)
                        .ge(ArchiveDestroyApproval::getDestroyedAt, from)
                        .le(ArchiveDestroyApproval::getDestroyedAt, to));
        for (ArchiveDestroyApproval approval : approvals) {
            total += parseIds(approval.getArchiveIds()).size();
        }
        return total;
    }

    private double averageArchiveDays(LocalDateTime from, LocalDateTime to) {
        List<OpArchive> list = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .isNotNull(OpArchive::getArchivedAt)
                .isNotNull(OpArchive::getCreateTime)
                .ge(OpArchive::getArchivedAt, from)
                .le(OpArchive::getArchivedAt, to));
        if (list.isEmpty()) {
            return 0d;
        }
        long days = 0;
        for (OpArchive a : list) {
            days += Math.max(0, ChronoUnit.DAYS.between(a.getCreateTime(), a.getArchivedAt()));
        }
        return Math.round(days * 10.0 / list.size()) / 10.0;
    }

    private List<Long> parseIds(String json) {
        List<Long> ids = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return ids;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            if (node.isArray()) {
                for (JsonNode item : node) {
                    if (item.isNumber()) {
                        ids.add(item.asLong());
                    } else {
                        try {
                            ids.add(Long.valueOf(item.asText()));
                        } catch (NumberFormatException ignored) {
                            // 跳过脏值，不因一条脏数据导致整份清册失败
                        }
                    }
                }
            }
        } catch (IOException e) {
            log.warn("[报表] 关联档案ID解析失败：{}", json);
        }
        return ids;
    }

    private String toCsv(String[] headers, List<String[]> rows, List<String[]> footer, int columns) {
        StringBuilder sb = new StringBuilder();
        sb.append(line(headers)).append("\r\n");
        for (String[] row : rows) {
            sb.append(line(row)).append("\r\n");
        }
        for (String[] row : footer) {
            sb.append(line(row)).append("\r\n");
        }
        return sb.toString();
    }

    private String line(String[] cells) {
        List<String> out = new ArrayList<>();
        for (String cell : cells) {
            String value = cell == null ? "" : cell;
            if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
                value = "\"" + value.replace("\"", "\"\"") + "\"";
            }
            out.add(value);
        }
        return String.join(",", out);
    }

    private String[] transferHeaders() {
        return new String[] {"序号", "交接单号", "档案号", "题名", "年度", "档案类型", "载体", "件数", "页数",
                "保管期限", "盒号", "货架号", "交出方", "接收方", "交接人", "交接时间", "备注"};
    }

    private String[] holdingHeaders() {
        return new String[] {"序号", "档案号", "题名", "年度/期间", "类型", "载体", "件数", "页数",
                "保管期限", "到期日", "盒号", "库位", "状态"};
    }

    private String[] destroyHeaders() {
        return new String[] {"序号", "销毁批次号", "档案号", "题名", "年度", "类型", "件数", "保管期限",
                "到期日", "销毁原因", "申请人", "审批人", "复核人", "审批时间", "销毁时间", "销毁方式",
                "销毁地点", "监销人", "回执号"};
    }

    private void appendGroup(List<String[]> rows, String label, Object data) {
        if (!(data instanceof List<?> list)) {
            return;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                rows.add(new String[] {label + "：" + map.get("key"), String.valueOf(map.get("value"))});
            }
        }
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "哈希计算失败");
        }
    }

    private String displayName() {
        return UserContext.get() == null || UserContext.get().getRealName() == null
                ? "系统" : UserContext.get().getRealName();
    }

    private String nameOf(Map<Long, String> names, Long id) {
        return id == null ? null : names.getOrDefault(id, String.valueOf(id));
    }

    private String supervisorNames(Map<Long, String> names, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        return ids.stream().map(id -> names.getOrDefault(id, String.valueOf(id)))
                .collect(Collectors.joining("、"));
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? null : time.format(CSV_TIME);
    }

    private String typeLabel(String type) {
        return TYPE_LABELS.getOrDefault(type, type == null ? "" : type);
    }

    private String carrierLabel(String carrier) {
        if (carrier == null) {
            return "";
        }
        return switch (carrier) {
            case "PAPER" -> "纸质";
            case "ELECTRONIC" -> "电子";
            case "BOTH" -> "电子与纸质";
            default -> carrier;
        };
    }

    private static Object valueOf(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (key.equalsIgnoreCase(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static int toInt(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 下载资源：路径 + 展示文件名。 */
    public record DownloadResource(Path path, String fileName) {
    }
}
