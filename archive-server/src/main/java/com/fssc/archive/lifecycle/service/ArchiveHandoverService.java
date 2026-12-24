package com.fssc.archive.lifecycle.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 实物档案交接服务 —— 生命周期「利用」阶段。
 *
 * <p>统一处理实物查阅、借阅、归还与转移。</p>
 *
 * <p><b>为什么三合一</b>：借阅、归还、转移本质是同一件事——「档案实物从 A 交到 B」。
 * 分三张表会产生三种状态口径，借阅中的卷被转移、归还后被销毁这类矛盾无法自动拦截。
 * 本服务用 {@code ar_handover.action} 统一建模，配合 {@code ArchiveLifecycleService}
 * 的 IN_USE / SHELVED 跃迁守卫，天然保证：借出中不能销毁、未归还不能转移。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveHandoverService {

    public static final String BORROW = "BORROW";
    public static final String RETURN = "RETURN";
    public static final String TRANSFER = "TRANSFER";

    private static final Set<String> OUTSTANDING_STATUSES = Set.of("PENDING", "APPROVED", "OVERDUE");
    private static final Set<String> RETURN_CONDITIONS = Set.of("INTACT", "DAMAGED", "MISSING");

    private final ArHandoverMapper handoverMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArchiveAccessLogMapper accessLogMapper;
    private final ArchiveLifecycleService lifecycleService;
    private final ArchiveBoxingService boxingService;
    private final ArArchiveBoxMapper boxMapper;
    private final SysAdminService sysAdminService;
    private final ObjectMapper objectMapper;

    /**
     * 发起实物借阅（由已批准的调阅申请触发）。
     *
     * <p>借出时从档案盒取出（box_id 留快照但不解除绑定，归还回原盒），
     * 生命周期推进到 IN_USE，此时销毁守卫会自动拦截。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long checkout(Long archiveId, Long accessLogId, String toParty,
                         Long custodianId, Integer borrowDays, String remark) {
        OpArchive a = requireArchive(archiveId);
        // 先判载体再判阶段：电子卷无论处于哪个阶段，结论都是“无需实物借阅”，
        // 先报阶段会把人引到“等入柜”的错误方向。
        if (!"PAPER".equals(a.getCarrierType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子件无需实物借阅，请走电子查阅授权");
        }
        String stage = a.getLifecycleStage() == null ? "SUBMITTED" : a.getLifecycleStage();
        if (!ArchiveLifecycleService.SHELVED.equals(stage)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "仅已入柜在架的实物档案可借出，当前阶段=" + ArchiveLifecycleService.stageLabel(stage));
        }
        if (toParty == null || toParty.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写接收方");
        }
        if (custodianId == null || custodianId <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择领用人");
        }
        sysAdminService.validateBusinessUsers(List.of(custodianId), "领用人");
        int days = borrowDays == null ? 15 : borrowDays;
        if (days <= 0 || days > 90) {
            throw new BizException(ErrorCode.PARAM_INVALID, "借用天数须在 1 至 90 天之间");
        }
        if (hasOutstanding(archiveId)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该档案尚有未归还的实物交接单，不得重复借出");
        }
        if (a.getBoxId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "纸质档案未绑定档案盒，不得借出");
        }
        ArchiveAccessLog accessLog = validateAccessLog(accessLogId, archiveId);
        String shelfCode = boxingService.shelfCodeOf(archiveId);
        if (shelfCode == null || shelfCode.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒未分配有效货架号，不得借出");
        }

        LocalDateTime now = LocalDateTime.now();
        ArHandover h = new ArHandover();
        h.setHandoverNo(nextNo("HO"));
        h.setArchiveId(archiveId);
        h.setAccessLogId(accessLogId);
        h.setAction(BORROW);
        h.setBoxId(a.getBoxId());
        h.setShelfCode(shelfCode);
        h.setFromParty("档案室");
        h.setToParty(toParty.trim());
        h.setCustodianId(custodianId);
        h.setItemList(itemList(a));
        h.setDueAt(now.plusDays(days));
        h.setActualAt(now);
        h.setStatus("APPROVED");
        h.setOperatorId(currentUserId());
        h.setRemark(remark);
        handoverMapper.insert(h);

        a.setLastHandoverId(h.getId());
        archiveMapper.updateById(a);
        if (accessLog != null) {
            accessLog.setHandoverId(h.getId());
            accessLog.setAccessedAt(now);
            accessLogMapper.updateById(accessLog);
        }
        boxingService.recordBorrowed(archiveId, a.getBoxId(), shelfCode);
        lifecycleService.advance(archiveId, ArchiveLifecycleService.IN_USE,
                "实物借出 交接单=" + h.getHandoverNo());
        log.info("[交接] 借出 {} 档案={} 领用人={}", h.getHandoverNo(), a.getArchiveNo(), custodianId);
        return h.getId();
    }

    /**
     * 归还（FM4-4）。检查状况，异常件标记并留痕；归还后生命周期回 SHELVED。
     */
    @Transactional(rollbackFor = Exception.class)
    public void returnArchive(Long handoverId, String condition, String remark, Long receiptFileId) {
        ArHandover borrow = handoverMapper.selectById(handoverId);
        if (borrow == null || !BORROW.equals(borrow.getAction())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "借阅交接单不存在：" + handoverId);
        }
        if ("COMPLETED".equals(borrow.getStatus())) return; // 幂等
        if (!Set.of("APPROVED", "OVERDUE").contains(borrow.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "当前交接单状态不可归还：" + borrow.getStatus());
        }
        String checkedCondition = condition == null ? "INTACT" : condition.trim().toUpperCase();
        if (!RETURN_CONDITIONS.contains(checkedCondition)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "归还状况取值非法：" + condition);
        }
        if (!"INTACT".equals(checkedCondition) && (remark == null || remark.isBlank())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "破损或缺失归还必须填写处理备注");
        }

        LocalDateTime now = LocalDateTime.now();
        ArHandover ret = new ArHandover();
        ret.setHandoverNo(nextNo("RT"));
        ret.setArchiveId(borrow.getArchiveId());
        ret.setAccessLogId(borrow.getAccessLogId());
        ret.setAction(RETURN);
        ret.setBoxId(borrow.getBoxId());
        ret.setShelfCode(borrow.getShelfCode());
        ret.setFromParty(borrow.getToParty());
        ret.setToParty("档案室");
        ret.setCustodianId(currentUserId());
        ret.setItemList(borrow.getItemList());
        ret.setConditionCheck(checkedCondition);
        ret.setReceiptFileId(receiptFileId);
        ret.setStatus("COMPLETED");
        ret.setActualAt(now);
        ret.setOperatorId(currentUserId());
        ret.setRemark(remark);
        handoverMapper.insert(ret);

        borrow.setStatus("COMPLETED");
        handoverMapper.updateById(borrow);
        OpArchive archive = requireArchive(borrow.getArchiveId());
        archive.setLastHandoverId(ret.getId());
        archiveMapper.updateById(archive);
        if (borrow.getAccessLogId() != null) {
            ArchiveAccessLog accessLog = accessLogMapper.selectById(borrow.getAccessLogId());
            if (accessLog != null) {
                accessLog.setHandoverId(ret.getId());
                accessLogMapper.updateById(accessLog);
            }
        }
        boxingService.recordReturned(borrow.getArchiveId(), borrow.getBoxId(), borrow.getShelfCode());
        lifecycleService.advance(borrow.getArchiveId(), ArchiveLifecycleService.SHELVED,
                "实物归还 交接单=" + ret.getHandoverNo() + " 状况=" + ret.getConditionCheck());
        log.info("[交接] 归还 {} 档案={} 状况={}", ret.getHandoverNo(),
                borrow.getArchiveId(), ret.getConditionCheck());
    }

    /**
     * 实物档案转移（FM2-7）：从一个保管单位/库位转到另一个，不改变在架状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long transfer(Long archiveId, String fromParty, String toParty,
                         Long newBoxId, String remark) {
        OpArchive a = requireArchive(archiveId);
        String stage = a.getLifecycleStage() == null ? "SUBMITTED" : a.getLifecycleStage();
        if (!ArchiveLifecycleService.SHELVED.equals(stage)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "仅已入柜在架的实物档案可转移，当前阶段=" + stage);
        }
        if (!"PAPER".equals(a.getCarrierType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子件无需实物转移");
        }
        if (a.getBoxId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "纸质档案未绑定档案盒，不得转移");
        }
        if (fromParty == null || fromParty.isBlank() || fromParty.trim().length() > 100
                || toParty == null || toParty.isBlank() || toParty.trim().length() > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "交出方和接收方均为必填，且不得超过 100 字");
        }
        if (newBoxId != null && !newBoxId.equals(a.getBoxId())) {
            boxingService.bindToBox(archiveId, newBoxId);
            a.setBoxId(newBoxId);
        }
        String shelfCode = boxingService.shelfCodeOf(archiveId);
        if (shelfCode == null || shelfCode.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标档案盒未分配有效货架号，不得转移");
        }
        ArHandover h = new ArHandover();
        h.setHandoverNo(nextNo("TR"));
        h.setArchiveId(archiveId);
        h.setAction(TRANSFER);
        h.setBoxId(a.getBoxId());
        h.setShelfCode(shelfCode);
        h.setFromParty(fromParty.trim());
        h.setToParty(toParty.trim());
        h.setItemList(itemList(a));
        h.setStatus("COMPLETED");
        h.setActualAt(LocalDateTime.now());
        h.setOperatorId(currentUserId());
        h.setRemark(remark);
        handoverMapper.insert(h);
        a.setLastHandoverId(h.getId());
        archiveMapper.updateById(a);
        log.info("[交接] 转移 {} 档案={} {} → {}", h.getHandoverNo(), a.getArchiveNo(),
                h.getFromParty(), h.getToParty());
        return h.getId();
    }

    /** 该档案是否有未归还交接单（销毁守卫用）。 */
    public boolean hasOutstanding(Long archiveId) {
        Long n = handoverMapper.selectCount(Wrappers.<ArHandover>lambdaQuery()
                .eq(ArHandover::getArchiveId, archiveId)
                .eq(ArHandover::getAction, BORROW)
                .in(ArHandover::getStatus, OUTSTANDING_STATUSES));
        return n != null && n > 0;
    }

    /** 列出档案的全部交接记录。 */
    public List<ArHandover> listByArchive(Long archiveId) {
        List<ArHandover> rows = handoverMapper.selectList(Wrappers.<ArHandover>lambdaQuery()
                .eq(ArHandover::getArchiveId, archiveId)
                .orderByDesc(ArHandover::getId));
        enrichDisplayFields(rows);
        return rows;
    }

    private void enrichDisplayFields(List<ArHandover> rows) {
        if (rows.isEmpty()) return;
        Set<Long> userIds = new HashSet<>();
        Set<Long> archiveIds = new HashSet<>();
        Set<Long> boxIds = new HashSet<>();
        for (ArHandover row : rows) {
            if (row.getCustodianId() != null) userIds.add(row.getCustodianId());
            if (row.getOperatorId() != null) userIds.add(row.getOperatorId());
            if (row.getArchiveId() != null) archiveIds.add(row.getArchiveId());
            if (row.getBoxId() != null) boxIds.add(row.getBoxId());
        }
        Map<Long, String> userNames = sysAdminService.displayNames(userIds);
        // 空集合不能直接进 selectBatchIds：MyBatis-Plus 会拼出 WHERE id IN ()，MySQL 语法错误。
        Map<Long, OpArchive> archives = archiveIds.isEmpty() ? Map.of()
                : archiveMapper.selectBatchIds(archiveIds).stream()
                        .collect(java.util.stream.Collectors.toMap(OpArchive::getId, item -> item));
        Map<Long, ArArchiveBox> boxes = boxIds.isEmpty() ? Map.of()
                : boxMapper.selectBatchIds(boxIds).stream()
                        .collect(java.util.stream.Collectors.toMap(ArArchiveBox::getId, item -> item));
        for (ArHandover row : rows) {
            row.setCustodianName(row.getCustodianId() == null ? null : userNames.get(row.getCustodianId()));
            row.setOperatorName(row.getOperatorId() == null ? null : userNames.get(row.getOperatorId()));
            OpArchive archive = row.getArchiveId() == null ? null : archives.get(row.getArchiveId());
            if (archive != null) {
                row.setArchiveNo(archive.getArchiveNo());
                row.setArchiveTitle(archive.getTitle());
            }
            // 电子卷没有盒位（box_id 为 NULL），Map.of 不接受 null 键，必须先判空再取
            ArArchiveBox box = row.getBoxId() == null ? null : boxes.get(row.getBoxId());
            if (box != null) row.setBoxNo(box.getBoxNo());
        }
    }

    public List<ArHandover> borrowRemindList(int aheadDays) {
        LocalDateTime deadline = LocalDate.now().plusDays(Math.max(0, aheadDays)).atTime(LocalTime.MAX);
        return handoverMapper.selectList(Wrappers.<ArHandover>lambdaQuery()
                .eq(ArHandover::getAction, BORROW)
                .in(ArHandover::getStatus, OUTSTANDING_STATUSES)
                .le(ArHandover::getDueAt, deadline)
                .orderByAsc(ArHandover::getDueAt));
    }

    /** 逾期未归还扫描（定时任务调用）。 */
    public List<ArHandover> overdueList() {
        return handoverMapper.selectList(Wrappers.<ArHandover>lambdaQuery()
                .eq(ArHandover::getAction, BORROW)
                .in(ArHandover::getStatus, Set.of("APPROVED", "OVERDUE"))
                .lt(ArHandover::getDueAt, LocalDateTime.now())
                .orderByAsc(ArHandover::getDueAt));
    }

    /** 标记逾期（不改业务状态，只发预警由调用方处理）。 */
    public int markOverdue() {
        List<ArHandover> overdue = overdueList();
        for (ArHandover h : overdue) {
            if (!"OVERDUE".equals(h.getStatus())) {
                h.setStatus("OVERDUE");
                handoverMapper.updateById(h);
            }
        }
        return overdue.size();
    }

    private String nextNo(String prefix) {
        String yyyy = String.valueOf(LocalDateTime.now().getYear());
        Long c = handoverMapper.selectCount(Wrappers.<ArHandover>lambdaQuery()
                .likeRight(ArHandover::getHandoverNo, prefix + yyyy));
        return String.format("%s%s%05d", prefix, yyyy, (c == null ? 0 : c) + 1);
    }

    /**
     * 实物借出的调阅凭证校验。
     *
     * <p><b>纸质借出一律要求已批准的实物调阅申请</b>：允许 {@code accessLogId} 为空就等于
     * 绕开调阅审批直接借出实物，与“借阅须先审批”的业务规则冲突。如将来确需“内部直接借出”，
     * 应另设权限码并单独留痕，不能复用本入口的静默放行。</p>
     */
    private ArchiveAccessLog validateAccessLog(Long accessLogId, Long archiveId) {
        if (accessLogId == null || accessLogId <= 0L) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "实物借出必须先有已批准的实物调阅申请，请先在【借阅利用】发起并完成审批");
        }
        ArchiveAccessLog accessLog = accessLogMapper.selectById(accessLogId);
        if (accessLog == null || !archiveId.equals(accessLog.getArchiveId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请不存在或不属于当前档案：" + accessLogId);
        }
        if (!"APPROVED".equals(accessLog.getApprovalStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "调阅申请尚未批准，不得办理实物借出");
        }
        if (!"PHYSICAL".equals(accessLog.getAccessMedium())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该调阅申请不是实物调阅，不得办理实物借出");
        }
        if (accessLog.getHandoverId() != null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该实物调阅申请已关联交接单，不得重复使用");
        }
        return accessLog;
    }

    private String itemList(OpArchive archive) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("archiveId", archive.getId());
        item.put("archiveNo", archive.getArchiveNo() == null ? "" : archive.getArchiveNo());
        try {
            return objectMapper.writeValueAsString(List.of(item));
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "交接件清单序列化失败");
        }
    }

    private OpArchive requireArchive(Long id) {
        OpArchive a = archiveMapper.selectById(id);
        if (a == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + id);
        return a;
    }

    private Long currentUserId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }
}
