package com.fssc.archive.lifecycle.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArFascicle;
import com.fssc.archive.lifecycle.entity.ArPrintJob;
import com.fssc.archive.lifecycle.mapper.ArFascicleMapper;
import com.fssc.archive.lifecycle.mapper.ArPrintJobMapper;
import com.fssc.archive.shelf.service.ShelfService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 分册与打印服务 —— 生命周期「整理」阶段的业务融合点。
 *
 * <p>提供档案分册、发票分册，以及报账单封面、凭证、归档封面、分册清单和发票清单打印。</p>
 *
 * <p><b>为什么不各写一个打印端点</b>：封面/清单只是「同一份卷内目录数据的不同视图」。
 * 本服务一处组装套打数据 {@link #printData()}，{@code printType} 决定视图模板，
 * 每次打印都落 {@code ar_print_job} 留痕——审计问"这卷封面什么时候打的、谁打的"能直接答。
 *
 * <p>纸质卷装订封册后，由调用方经 {@code ArchiveLifecycleService.advance(ARCHIVING)} 进入审批。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveFascicleService {

    /** 打印类型常量 */
    public static final String BILL_COVER = "BILL_COVER";
    public static final String VOUCHER = "VOUCHER";
    public static final String ARCHIVE_COVER = "ARCHIVE_COVER";
    public static final String FASCICLE_LIST = "FASCICLE_LIST";
    public static final String INVOICE_LIST = "INVOICE_LIST";

    public static final String FASC_ARCHIVE = "ARCHIVE";
    public static final String FASC_INVOICE = "INVOICE";

    private final ArFascicleMapper fascicleMapper;
    private final ArPrintJobMapper printJobMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper itemMapper;
    private final ArchiveLifecycleService lifecycleService;
    private final ShelfService shelfService;
    private final ObjectMapper objectMapper;

    /**
     * 自动分册：按卷内件拆分。
     *
     * <p>DA/T 22—2015 以"件"为最小整理单位；本方法把件按每册 {@code itemsPerFascicle} 组装，
     * 电子卷也可分册（只是不强制编页）。发票类件（billType=INVOICE）归入 INVOICE 分册。
     *
     * @param archiveId        档案卷ID
     * @param itemsPerFascicle 每册件数（<=0 表示全部装一册）
     * @return 生成的分册列表
     */
    @Transactional(rollbackFor = Exception.class)
    public List<ArFascicle> generate(Long archiveId, int itemsPerFascicle) {
        if (itemsPerFascicle > 500) {
            throw new BizException(ErrorCode.PARAM_INVALID, "每册件数须在 1～500 之间");
        }
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + archiveId);
        }
        if (!ArchiveLifecycleService.SUBMITTED.equals(
                archive.getLifecycleStage() == null ? ArchiveLifecycleService.SUBMITTED : archive.getLifecycleStage())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "仅「已收集待整理」阶段可分册");
        }
        List<OpArchiveItem> items = itemMapper.selectList(Wrappers.<OpArchiveItem>lambdaQuery()
                .eq(OpArchiveItem::getArchiveId, archiveId)
                .orderByAsc(OpArchiveItem::getSeqNo));
        if (items.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "卷内无件，无法分册");
        }

        // 先清掉旧分册（未封册的才可重分）；必须物理删除，逻辑删除会让旧分册号继续占用唯一键
        List<ArFascicle> old = listByArchive(archiveId);
        for (ArFascicle f : old) {
            if (f.getSealed() != null && f.getSealed() == 1) {
                throw new BizException(ErrorCode.PARAM_INVALID, "已有封册，不得重新分册：" + f.getFascicleNo());
            }
            // 显式 set(null)：实体 update 会按非空字段拼 SET，fascicleId 为 null 时 SQL 没有 SET 子句而被拒
            itemMapper.update(null, Wrappers.<OpArchiveItem>lambdaUpdate()
                    .eq(OpArchiveItem::getFascicleId, f.getId())
                    .set(OpArchiveItem::getFascicleId, null));
        }
        if (!old.isEmpty()) {
            fascicleMapper.physicalDeleteByArchive(archiveId);
        }

        int per = itemsPerFascicle <= 0 ? items.size() : itemsPerFascicle;
        List<ArFascicle> result = new ArrayList<>();
        int pageCursor = 1;
        for (int from = 0, seq = 1; from < items.size(); from += per, seq++) {
            List<OpArchiveItem> part = items.subList(from, Math.min(from + per, items.size()));
            boolean invoiceFascicle = part.stream().allMatch(i -> "INVOICE".equalsIgnoreCase(i.getBillType()));
            ArFascicle f = new ArFascicle();
            f.setArchiveId(archiveId);
            f.setFascicleNo(nextFascicleNo(archive.getArchiveNo(), seq));
            f.setFascicleType(invoiceFascicle ? FASC_INVOICE : FASC_ARCHIVE);
            f.setSeqNo(seq);
            f.setItemCount(part.size());
            f.setPageFrom(pageCursor);
            int lastPage = pageCursor;
            for (OpArchiveItem i : part) {
                int pc = i.getPageCount() == null ? 0 : i.getPageCount();
                lastPage += pc;
            }
            f.setPageTo(Math.max(pageCursor, lastPage - 1));
            f.setTotalPages(Math.max(1, lastPage - pageCursor));
            f.setSealed(0);
            fascicleMapper.insert(f);
            for (OpArchiveItem i : part) {
                OpArchiveItem bind = new OpArchiveItem();
                bind.setFascicleId(f.getId());
                itemMapper.update(bind,
                        Wrappers.<OpArchiveItem>lambdaUpdate().eq(OpArchiveItem::getId, i.getId()));
            }
            pageCursor = lastPage;
            result.add(f);
        }
        archive.setFascicleCount(result.size());
        archiveMapper.updateById(archive);
        log.info("[分册] 档案 {} 生成 {} 册（每册 {} 件）", archive.getArchiveNo(), result.size(), per);
        return result;
    }

    /** 装订封册（进入归档审批前的必要动作）。 */
    @Transactional(rollbackFor = Exception.class)
    public void seal(Long fascicleId) {
        ArFascicle f = fascicleMapper.selectById(fascicleId);
        if (f == null) throw new BizException(ErrorCode.PARAM_INVALID, "分册不存在：" + fascicleId);
        if (f.getSealed() != null && f.getSealed() == 1) return;
        if (f.getCoverPrintedAt() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "分册封面未打印，不得装订封册");
        }
        f.setSealed(1);
        fascicleMapper.updateById(f);
    }

    /** 装订全部已打印封面的分册。 */
    @Transactional(rollbackFor = Exception.class)
    public int sealAll(Long archiveId) {
        List<ArFascicle> fs = listByArchive(archiveId);
        int n = 0;
        for (ArFascicle f : fs) {
            if (f.getCoverPrintedAt() != null && (f.getSealed() == null || f.getSealed() == 0)) {
                seal(f.getId());
                n++;
            }
        }
        return n;
    }

    /** 列出档案的分册。 */
    public List<ArFascicle> listByArchive(Long archiveId) {
        return fascicleMapper.selectList(Wrappers.<ArFascicle>lambdaQuery()
                .eq(ArFascicle::getArchiveId, archiveId)
                .orderByAsc(ArFascicle::getSeqNo));
    }

    /**
     * 生成套打数据（所有打印类型共用一份目录数据源）。
     *
     * <p>返回结构：{@code archive} 档案头 + {@code fascicles} 分册清单 + {@code items} 卷内件目录。
     * 前端据此渲染封面/清单，打印动作本身落 {@code ar_print_job} 留痕。
     */
    public Map<String, Object> printData(Long archiveId, Long fascicleId) {
        OpArchive a = archiveMapper.selectById(archiveId);
        if (a == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + archiveId);
        Map<String, Object> location = shelfService.locationOf(archiveId);
        LambdaQueryWrapper<OpArchiveItem> iq = Wrappers.<OpArchiveItem>lambdaQuery()
                .eq(OpArchiveItem::getArchiveId, archiveId);
        if (fascicleId != null) iq.eq(OpArchiveItem::getFascicleId, fascicleId);
        List<OpArchiveItem> items = itemMapper.selectList(iq.orderByAsc(OpArchiveItem::getSeqNo));

        Map<String, Object> head = new HashMap<>();
        head.put("archiveNo", a.getArchiveNo());
        head.put("title", a.getTitle());
        head.put("archiveType", a.getArchiveType());
        head.put("archiveYear", a.getArchiveYear());
        head.put("archivePeriod", a.getArchivePeriod());
        head.put("retentionYears", a.getRetentionYears());
        head.put("destroyDate", a.getDestroyDate());
        head.put("companyId", a.getCompanyId());
        head.put("carrierType", a.getCarrierType());
        head.put("policyMode", a.getPolicyMode());
        head.put("itemCount", items.size());
        head.put("location", location);

        List<Map<String, Object>> catalog = new ArrayList<>();
        for (OpArchiveItem i : items) {
            Map<String, Object> row = new HashMap<>();
            row.put("seqNo", i.getSeqNo());
            row.put("title", i.getTitle());
            row.put("billNo", i.getBillNo());
            row.put("voucherNo", i.getVoucherNo());
            row.put("itemDate", i.getItemDate());
            row.put("pageFrom", i.getPageFrom());
            row.put("pageCount", i.getPageCount());
            row.put("fileCount", i.getFileIds() == null ? 0 : i.getFileIds().split(",").length);
            row.put("amount", i.getAmount());
            row.put("fascicleId", i.getFascicleId());
            catalog.add(row);
        }
        return Map.of(
                "archive", head,
                "fascicles", listByArchive(archiveId),
                "items", catalog);
    }

    /**
     * 打印并留痕（封面 / 清单 / 凭证统一入口）。
     *
     * @param printType 打印类型（见常量）
     * @return 打印批次号
     */
    @Transactional(rollbackFor = Exception.class)
    public String print(Long archiveId, Long fascicleId, String printType, int copies) {
        if (printType == null || !List.of(BILL_COVER, VOUCHER, ARCHIVE_COVER,
                FASCICLE_LIST, INVOICE_LIST).contains(printType)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "打印类型非法：" + printType);
        }
        if (copies < 1 || copies > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "打印份数须在 1~100 之间");
        }
        Map<String, Object> data = printData(archiveId, fascicleId);
        ArPrintJob job = new ArPrintJob();
        job.setPrintNo(nextPrintNo());
        job.setPrintType(printType);
        job.setArchiveId(archiveId);
        job.setFascicleId(fascicleId);
        job.setTemplateCode("DEFAULT_" + printType);
        job.setCopies(copies);
        job.setContentJson(toJson(data));
        job.setPrintedAt(LocalDateTime.now());
        job.setOperatorId(UserContext.get() == null ? null : UserContext.get().getUserId());
        printJobMapper.insert(job);

        // 打印封面/清单后回写分册打印时间，作为封册守卫依据
        if (fascicleId != null && (ARCHIVE_COVER.equals(printType) || BILL_COVER.equals(printType))) {
            ArFascicle f = fascicleMapper.selectById(fascicleId);
            if (f != null) { f.setCoverPrintedAt(LocalDateTime.now()); fascicleMapper.updateById(f); }
        } else if (fascicleId != null && (FASCICLE_LIST.equals(printType) || INVOICE_LIST.equals(printType))) {
            ArFascicle f = fascicleMapper.selectById(fascicleId);
            if (f != null) { f.setListPrintedAt(LocalDateTime.now()); fascicleMapper.updateById(f); }
        }
        log.info("[打印] 档案 {} 类型 {} 批次 {}", archiveId, printType, job.getPrintNo());
        return job.getPrintNo();
    }

    /** 打印历史。 */
    public List<ArPrintJob> listPrintJobs(Long archiveId) {
        return printJobMapper.selectList(Wrappers.<ArPrintJob>lambdaQuery()
                .eq(ArPrintJob::getArchiveId, archiveId)
                .orderByDesc(ArPrintJob::getId));
    }

    private String nextFascicleNo(String archiveNo, int seq) {
        return archiveNo + "-F" + String.format("%02d", seq);
    }

    private String nextPrintNo() {
        String yyyy = String.valueOf(LocalDateTime.now().getYear());
        Long c = printJobMapper.selectCount(Wrappers.<ArPrintJob>lambdaQuery()
                .likeRight(ArPrintJob::getPrintNo, "PR" + yyyy));
        return String.format("PR%s%05d", yyyy, (c == null ? 0 : c) + 1);
    }

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "套打数据序列化失败");
        }
    }
}
