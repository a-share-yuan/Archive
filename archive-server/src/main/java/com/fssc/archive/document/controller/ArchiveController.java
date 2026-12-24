package com.fssc.archive.document.controller;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageQuery;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.dto.ArchiveBatchDtos.ArchiveExportItem;
import com.fssc.archive.document.dto.ArchiveBatchDtos.BatchResult;
import com.fssc.archive.document.dto.ArchiveBatchDtos.IdBatchRequest;
import com.fssc.archive.document.dto.ArchiveBatchDtos.MoveBatchRequest;
import com.fssc.archive.document.dto.ArchiveBatchDtos.PrintBatchRequest;
import com.fssc.archive.document.dto.ManualArchiveRequest;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.service.ArchiveBatchService;
import com.fssc.archive.document.service.ArchiveDestroyService;
import com.fssc.archive.document.service.ArchiveLocalFileService;
import com.fssc.archive.document.service.ArchiveLabelService;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.document.service.ArchiveVolumeService;
import com.fssc.archive.document.service.BillArchiveService;
import com.fssc.archive.framework.facade.dto.BillArchiveDTO;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.security.annotation.RequiresFeature;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.framework.datasource.FsscDataSource;

import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.framework.tenant.TenantContext;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tenant/compliance/archive")
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveController {

    private final ArchiveService archiveService;
    private final ArchiveBatchService archiveBatchService;
    private final ArchiveDestroyService archiveDestroyService;
    /** 组卷编排（一卷多件） */
    private final ArchiveVolumeService archiveVolumeService;
    /** 待归档单据候选检索 */
    private final BillArchiveService billArchiveService;
    /** 卷内文件取流（档案域这条腿，不要绕开共享附件白名单） */
    private final AccountingSystemPort accounting;
    private final ArchiveLocalFileService localFileService;
    private final ArchiveLabelService archiveLabelService;

    /**
     * 将单据编号解析为数字 ID；空值按无来源单据处理。
     * 非数字输入转为参数业务异常，避免把转换异常暴露为服务端错误。
     */
    private static Long parseBillId(Object raw) {
        if (raw == null) {
            return 0L;
        }
        String s = raw.toString().trim();
        if (s.isEmpty()) {
            return 0L;
        }
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException ex) {
            throw new BizException(
                    ErrorCode.PARAM_INVALID,
                    "归档失败：单据编号须为数字ID，收到非数字编号「" + s + "」。请通过单据列表选择单据后归档");
        }
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "创建档案")
    @PostMapping("/create")
    public Result<Long> create(@RequestBody Map<String, Object> req) {
        Long billId = parseBillId(req.get("billId"));
        // 必填项不代填默认值，由 ArchiveService 按前端同一规则拒绝缺失的档案类型与年度。
        String archiveType = req.get("archiveType") != null ? req.get("archiveType").toString() : null;
        Integer archiveYear = req.get("archiveYear") != null && !req.get("archiveYear").toString().isBlank()
                ? Integer.valueOf(req.get("archiveYear").toString()) : null;
        String archivePeriod = req.get("archivePeriod") != null ? req.get("archivePeriod").toString() : null;
        Integer retentionPeriod = req.get("retentionPeriod") != null && !req.get("retentionPeriod").toString().isBlank()
                ? Integer.valueOf(req.get("retentionPeriod").toString()) : null;
        // 载体类型由建卷请求透传，缺省由服务层归一为 PAPER。
        String carrierType = req.get("carrierType") != null ? req.get("carrierType").toString() : null;
        return Result.success(archiveService.createArchive(billId, archiveType, archiveYear, archivePeriod,
                retentionPeriod, carrierType));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "手动录入案卷")
    @PostMapping("/manual-volume")
    public Result<Map<String, Object>> createManualVolume(@RequestBody ManualArchiveRequest request) {
        OpArchive archive = archiveService.createManualArchive(request);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("archive", archive);
        data.put("items", archiveService.listVolumeItems(archive.getId()));
        return Result.success(data);
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}/local-files")
    public Result<List<Map<String, Object>>> listLocalFiles(@PathVariable Long id) {
        archiveService.getById(id);
        return Result.success(localFileService.listLocalFiles(id));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "手动案卷上传电子文件")
    @PostMapping("/{id}/items/{itemId}/local-files")
    public Result<Map<String, Object>> uploadLocalFile(@PathVariable Long id,
                                                       @PathVariable Long itemId,
                                                       @RequestParam("file") MultipartFile file) {
        return Result.success(localFileService.upload(id, itemId, file));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "手动案卷删除本机文件")
    @DeleteMapping("/{id}/local-files/{fileId}")
    public Result<Void> deleteLocalFile(@PathVariable Long id, @PathVariable Long fileId) {
        localFileService.delete(id, fileId);
        return Result.success();
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "OTHER", desc = "手动案卷本机文件取流")
    @GetMapping("/{id}/local-files/{fileId}/download")
    public ResponseEntity<Resource> downloadLocalFile(@PathVariable Long id, @PathVariable Long fileId) {
        archiveService.getById(id);
        ArchiveLocalFileService.LocalFileDownload download = localFileService.resolveDownload(id, fileId);
        String encoded = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        (download.inline() ? "inline" : "attachment") + "; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(download.contentType()))
                .body(download.resource());
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:archive")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "执行归档")
    @PostMapping("/{id}/archive")
    public Result<Void> archive(@PathVariable Long id) {
        archiveService.archive(id);
        return Result.success();
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:archive")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "批量执行归档")
    @PostMapping("/batch/archive")
    public Result<BatchResult<Void>> batchArchive(@RequestBody IdBatchRequest request) {
        return Result.success(archiveBatchService.archive(request));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "EXPORT", desc = "批量导出档案目录")
    @PostMapping("/batch/export")
    public Result<BatchResult<ArchiveExportItem>> batchExport(@RequestBody IdBatchRequest request) {
        return Result.success(archiveBatchService.export(request));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "PRINT", desc = "批量打印档案")
    @PostMapping("/batch/print")
    public Result<BatchResult<String>> batchPrint(@RequestBody PrintBatchRequest request) {
        return Result.success(archiveBatchService.print(request));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "批量移库")
    @PostMapping("/batch/move")
    public Result<BatchResult<Long>> batchMove(@RequestBody MoveBatchRequest request) {
        return Result.success(archiveBatchService.move(request));
    }

    /**
     * 发起档案销毁申请；销毁不可逆，不直接改写销毁状态。
     * 由 {@link ArchiveDestroyService#createDestroyRequest} 执行到期校验、双人复核双签与
     * FM_DESTROY 流程；仅审批闭环后的 {@link ArchiveDestroyService#executeDestroy} 落地 DISPOSED。
     * 缺少理由时由服务层拒绝。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:destroy")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "发起档案销毁申请")
    @PostMapping("/{id}/destroy")
    public Result<Long> destroy(@PathVariable Long id,
                                @RequestParam(required = false) String reason) {
        // 申请人取登录态（引擎线程无登录态时保持 null，不造假人）
        LoginUser cu = UserContext.get();
        Long applicantId = cu == null ? null : cu.getUserId();
        return Result.success(archiveDestroyService.createDestroyRequest(List.of(id), reason, applicantId));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}")
    public Result<OpArchive> getById(@PathVariable Long id) {
        return Result.success(archiveService.getById(id));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}/label")
    public Result<ArchiveLabelService.ArchiveLabel> label(@PathVariable Long id) {
        return Result.success(archiveLabelService.createLabel(id));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/scan/resolve")
    public Result<OpArchive> resolveScan(@RequestParam String token) {
        return Result.success(archiveLabelService.resolveScan(token));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/page")
    public Result<PageResult<OpArchive>> page(PageQuery query,
                                                    @RequestParam(required = false) String archiveType,
                                                    @RequestParam(required = false) Integer archiveYear,
                                                    @RequestParam(required = false) String archiveStatus,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) Integer yearFrom,
                                                    @RequestParam(required = false) Integer yearTo,
                                                    @RequestParam(required = false) Integer retentionYears,
                                                    @RequestParam(required = false) Long filingUserId,
                                                    @RequestParam(required = false)
                                                    @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
                                                    java.time.LocalDate archivedFrom,
                                                    @RequestParam(required = false)
                                                    @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
                                                    java.time.LocalDate archivedTo,
                                                    @RequestParam(required = false) Integer expiringDays,
                                                    @RequestParam(required = false, defaultValue = "false") boolean fullText,
                                                    @RequestParam(required = false) String sortBy,
                                                    @RequestParam(required = false) String sortDir) {
        // 关键词与组合条件统一下推到服务端；fullText 覆盖件题名、附件文件名和取证包清单。
        return Result.success(archiveService.page(query.getPageNum(), query.getPageSize(),
                archiveType, archiveYear, archiveStatus, keyword,
                yearFrom, yearTo, retentionYears, filingUserId, archivedFrom, archivedTo, expiringDays,
                fullText, sortBy, sortDir));
    }

    /**
     * 只读校验：本 GET 仅重算比对并返回布尔，不写状态或更新时间。
     * 状态落库与校验人记录统一走显式 POST {@code /{id}/verify}（见 {@link #verifyFull}）。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}/verify")
    public Result<Boolean> verify(@PathVariable Long id) {
        return Result.success(archiveService.verifyIntegrity(id));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/expiring")
    public Result<List<OpArchive>> listExpiring(@RequestParam(defaultValue = "30") int days) {
        return Result.success(archiveService.listExpiringSoon(days));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/list")
    public Result<List<OpArchive>> list(@RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String archiveType,
                                             @RequestParam(required = false) Integer archiveYear,
                                             @RequestParam(required = false, defaultValue = "false") boolean fullText) {
        return Result.success(archiveService.search(keyword, archiveType, archiveYear, fullText));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(required = false) Integer year) {
        return Result.success(archiveService.getArchiveStats(year));
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "自动归档")
    @PostMapping("/auto-archive")
    public Result<Long> autoArchive(@RequestBody Map<String, Object> req) {
        Long billId = parseBillId(req.get("billId"));
        String archiveType = (String) req.getOrDefault("archiveType", "EXPENSE");
        Integer archiveYear = req.get("archiveYear") != null ? Integer.valueOf(req.get("archiveYear").toString()) : LocalDate.now().getYear();
        String archivePeriod = (String) req.getOrDefault("archivePeriod", "");
        return Result.success(archiveService.autoArchive(billId, archiveType, archiveYear, archivePeriod));
    }

    /**
     * 显式写端点：完整性校验并持久化结论。
     * GET {@code /{id}/verify} 只读；本 POST 写入 {@code integrity_status}，
     * 校验人由 {@code @OperLog} 切面记录。响应为 VERIFIED/MISMATCH/UNVERIFIABLE 三态。
     *
     * <p>写入结论属写动作，权限用 {@code compliance:archive:create}；
     * 只读账号只保留 GET {@code /{id}/verify} 的即时比对，不落库。</p>
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "档案完整性校验")
    @PostMapping("/{id}/verify")
    public Result<Map<String, Object>> verifyFull(@PathVariable Long id) {
        return Result.success(archiveService.verifyIntegrityFull(id));
    }

    /**
     * 按卷重算并回灌完整性哈希。
     *
     * <p>仅在档案编号或编码结构变更后重新封存快照。哈希输入包含编号、编码与载体文件 MD5，
     * 编号变更会使既有快照失配；重算使用当前真实快照，文件被改动时后续校验仍会报不一致。</p>
     *
     * <p>沿用执行归档权限，因为该操作改变归档完整性结论。</p>
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:archive")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "按卷重算完整性哈希")
    @PostMapping("/{id}/resign")
    public Result<Map<String, Object>> resign(@PathVariable Long id) {
        return Result.success(archiveService.resignIntegrity(id));
    }

    /**
     * 修改案卷载体类型（纸质/电子）。仅待归档卷可改，避免审批内容与归档结论不一致。
     * 写入权限与卷内件维护共用 {@code compliance:archive:create}。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "修改案卷载体类型")
    @PostMapping("/{id}/carrier")
    public Result<Void> updateCarrier(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        archiveService.updateCarrier(id, req.get("carrierType") == null ? null : req.get("carrierType").toString());
        return Result.success();
    }

    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/search")
    public Result<List<OpArchive>> search(@RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String archiveType,
                                                @RequestParam(required = false) Integer archiveYear,
                                                @RequestParam(required = false, defaultValue = "false") boolean fullText) {
        return Result.success(archiveService.search(keyword, archiveType, archiveYear, fullText));
    }

    // 案卷与卷内件按一卷多件建模；读取和写入分别沿用 list、create 权限。

    /** 卷内目录（件号正序，含文件数）。 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}/items")
    public Result<List<OpArchiveItem>> items(@PathVariable Long id) {
        return Result.success(archiveService.listVolumeItems(id));
    }

    /** 待归档单据候选：按业务单号、题名或凭证号检索，供立卷选择器使用。 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @GetMapping("/source-bills/page")
    public Result<PageResult<BillArchiveDTO>> sourceBillsPage(
            PageQuery query, @RequestParam(required = false) String keyword) {
        return Result.success(billArchiveService.pendingBills(
                query.getPageNum(), query.getPageSize(), null, keyword, null));
    }

    /** 新建案卷并一次挂多件（顺序即件号）。 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "INSERT", desc = "新建案卷（多件入卷）")
    @PostMapping("/create-volume")
    public Result<Long> createVolume(@RequestBody Map<String, Object> req) {
        String archiveType = req.get("archiveType") == null ? null : req.get("archiveType").toString();
        Integer archiveYear = req.get("archiveYear") == null ? null : Integer.valueOf(req.get("archiveYear").toString());
        String archivePeriod = req.get("archivePeriod") == null ? null : req.get("archivePeriod").toString();
        Integer retention = req.get("retentionPeriod") == null ? null : Integer.valueOf(req.get("retentionPeriod").toString());
        // 组卷与单卷建卷共用载体类型口径，缺省归一为 PAPER。
        String carrierType = req.get("carrierType") == null ? null : req.get("carrierType").toString();
        return Result.success(archiveVolumeService.createVolume(archiveType, archiveYear, archivePeriod, retention,
                parseBillIds(req.get("billIds")), carrierType));
    }

    /** 向待归档卷追加件（同卷重复加件＝幂等，全重复时如实报错）。 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "案卷追加卷内件")
    @PostMapping("/{id}/items")
    public Result<Integer> addItems(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        return Result.success(archiveVolumeService.addItems(id, parseBillIds(req.get("billIds"))));
    }

    /**
     * 件级编页：起页与页数同时设置，两者同为 0 或空时清除该件页号。
     *
     * <p>写入权限与增删卷内件共用 {@code compliance:archive:create}；仅待归档卷可修改。</p>
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "案卷件级编页")
    @PostMapping("/{id}/items/{itemId}/pages")
    public Result<Void> updateItemPages(@PathVariable Long id, @PathVariable Long itemId,
                                        @RequestBody Map<String, Object> req) {
        archiveService.updateItemPages(id, itemId,
                req.get("pageFrom") == null ? null : Integer.valueOf(req.get("pageFrom").toString()),
                req.get("pageCount") == null ? null : Integer.valueOf(req.get("pageCount").toString()));
        return Result.success();
    }

    /** 把一件移出本卷（只解绑，不要动单据、不要动卷）。 */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "案卷移出卷内件")
    @DeleteMapping("/{id}/items/{itemId}")
    public Result<Void> removeItem(@PathVariable Long id, @PathVariable Long itemId) {
        archiveVolumeService.removeItem(id, itemId);
        return Result.success();
    }

    /**
     * 删除空案卷（仅「待归档」且卷内 0 件）。
     *
     * <p>仅删除待归档且卷内 0 件的案卷；删除的是登记，不是已定稿档案。
     * 写码与建卷共用 {@code compliance:archive:create}。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "DELETE", desc = "删除空案卷")
    @DeleteMapping("/{id}")
    public Result<Void> deleteEmptyVolume(@PathVariable Long id) {
        archiveService.deleteEmptyVolume(id);
        return Result.success();
    }

    /**
     * 档案岗看自己案卷里有哪些文件、叫什么名。
     *
     * <p>访问边界：卷本身可见（{@code ArchiveService.getById}），且文件必须来自该卷内件清单。
     * 不将档案岗加入共享附件白名单，避免任意档案岗读取全租户文件。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}/files")
    public Result<List<Map<String, Object>>> volumeFiles(@PathVariable Long id) {
        archiveService.getById(id);
        List<OpArchiveItem> items = archiveService.listVolumeItems(id);
        // 一次取回全量元数据，避免逐件查库；顺序按「件号 → 件内顺序」展开，
        // 不再把整卷文件拍平（拍平后同名件号无法区分归属，前端只能靠猜）。
        Map<Long, SysFile> metadata = loadRemoteMetadata(items);
        Map<Long, List<Map<String, Object>>> localsByItem = localFilesByItem(id);
        List<Map<String, Object>> out = new ArrayList<>();
        for (OpArchiveItem item : items) {
            out.addAll(rowsOfItem(item, metadata, localsByItem.get(item.getId())));
        }
        return Result.success(out);
    }

    /**
     * 单件的电子文件清单。
     *
     * <p>卷内目录逐件展开走这里：附件本来就属于「件」（DA/T 22—2015 5.1.1 正文、附件为一件），
     * 不是卷的附属物。按件取流才能做到「这一件的发票和审批单」而不是「这一卷里某个文件」。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @GetMapping("/{id}/items/{itemId}/files")
    public Result<List<Map<String, Object>>> itemFiles(@PathVariable Long id, @PathVariable Long itemId) {
        archiveService.getById(id);
        OpArchiveItem item = archiveService.listVolumeItems(id).stream()
                .filter(row -> itemId.equals(row.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.PARAM_INVALID,
                        "卷内件 " + itemId + " 不属于案卷 " + id));
        Map<Long, SysFile> metadata = loadRemoteMetadata(List.of(item));
        return Result.success(rowsOfItem(item, metadata, localFilesByItem(id).get(itemId)));
    }

    /** 远端（来源系统）文件元数据一次取回。 */
    private Map<Long, SysFile> loadRemoteMetadata(List<OpArchiveItem> items) {
        List<Long> fileIds = new ArrayList<>();
        for (OpArchiveItem item : items) {
            for (String ref : splitFileRefs(item.getFileIds())) {
                if (ref.matches("\\d+")) {
                    fileIds.add(Long.valueOf(ref));
                }
            }
        }
        if (fileIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysFile> metadata = new HashMap<>();
        for (SysFile f : accounting.listFiles(TenantContext.getTenantId(), fileIds)) {
            metadata.put(f.getId(), f);
        }
        return metadata;
    }

    /** 本系统上传的附件按件归组；件内顺序由附件表的 sort_no 决定。 */
    private Map<Long, List<Map<String, Object>>> localFilesByItem(Long archiveId) {
        Map<Long, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> row : localFileService.listLocalFiles(archiveId)) {
            Object itemId = row.get("itemId");
            if (itemId instanceof Long iid) {
                grouped.computeIfAbsent(iid, k -> new ArrayList<>()).add(row);
            }
        }
        return grouped;
    }

    /** 一件的电子文件：先来源系统原始件（正文），再本系统上传的附件（附件在后）。 */
    private List<Map<String, Object>> rowsOfItem(OpArchiveItem item, Map<Long, SysFile> metadata,
                                                 List<Map<String, Object>> locals) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String ref : splitFileRefs(item.getFileIds())) {
            if (!ref.matches("\\d+")) {
                continue;
            }
            Long fid = Long.valueOf(ref);
            SysFile file = metadata.get(fid);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("fileId", fid);
            row.put("fileName", file == null ? null : file.getFileName());
            row.put("fileSize", file == null ? null : file.getFileSize());
            row.put("fileMd5", file == null ? null : file.getFileMd5());
            row.put("seqNo", item.getSeqNo());
            row.put("itemId", item.getId());
            row.put("docRole", "VOUCHER");
            row.put("source", "来源系统原始件");
            rows.add(row);
        }
        if (locals != null) {
            rows.addAll(locals);
        }
        return rows;
    }

    private static List<String> splitFileRefs(String raw) {
        List<String> out = new ArrayList<>();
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

    /**
     * 卷内校验通过后签发一次性下载令牌。
     * 令牌由 {@code FileService} 签发，取流走 {@code /system/file/download?token=}。
     * 调用前已校验文件属于当前可见案卷，令牌本身作为下载凭证。
     */
    @RequiresFeature("FSSC_ARCHIVE")
    @RequiresPerm("compliance:archive:list")
    @OperLog(module = "ARCHIVE", operType = "OTHER", desc = "案卷卷内文件取流")
    @PostMapping("/{id}/files/{fileId}/token")
    public Result<String> volumeFileToken(@PathVariable Long id, @PathVariable Long fileId) {
        archiveService.getById(id);
        boolean owned = false;
        for (OpArchiveItem item : archiveService.listVolumeItems(id)) {
            if (item.getFileIds() == null || item.getFileIds().isBlank()) {
                continue;
            }
            for (String s : item.getFileIds().split(",")) {
                if (s.trim().equals(String.valueOf(fileId))) {
                    owned = true;
                    break;
                }
            }
        }
        if (!owned) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "该文件不在本案卷的卷内清单里，无权调取");
        }
        String token = accounting.createDownloadToken(TenantContext.getTenantId(), fileId);
        if (token == null || token.isBlank()) {
            throw new BizException(ErrorCode.SYSTEM_ERROR,
                    "下载令牌签发失败，请稍后重试");
        }
        return Result.success(token);
    }

    /** 解析单据 ID 数组或逗号串；非法项直接拒绝，避免漏件。 */
    private static List<Long> parseBillIds(Object raw) {
        List<Long> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        List<?> list = raw instanceof List<?> l ? l
                : Arrays.stream(raw.toString().split(",")).map(s -> (Object) s).collect(Collectors.toList());
        for (Object o : list) {
            if (o == null || o.toString().isBlank()) {
                continue;
            }
            try {
                out.add(Long.valueOf(o.toString().trim()));
            } catch (NumberFormatException ex) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "入卷单据须为数字ID，收到「" + o + "」；请从待归档清单勾选单据");
            }
        }
        return out;
    }
}
