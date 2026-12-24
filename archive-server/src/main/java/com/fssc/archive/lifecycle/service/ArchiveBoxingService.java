package com.fssc.archive.lifecycle.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.lifecycle.entity.ArBoxOperation;
import com.fssc.archive.lifecycle.entity.ArBoxing;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.entity.ArchiveCarrier;
import com.fssc.archive.lifecycle.mapper.ArBoxOperationMapper;
import com.fssc.archive.lifecycle.mapper.ArBoxingMapper;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 装箱入柜服务 —— 生命周期「入库」阶段。
 *
 * <p>覆盖卷→盒绑定、换盒/出盒、封盒/拆封、整盒移库与实物入柜。
 * 卷级动作留痕到 {@code ar_boxing}，盒级动作留痕到 {@code ar_box_operation}；
 * 所有写操作使用独立事务，盒状态变更用条件更新防并发。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveBoxingService {

    private final OpArchiveMapper archiveMapper;
    private final ArArchiveBoxMapper boxMapper;
    private final ArShelfMapper shelfMapper;
    private final ArBoxingMapper boxingMapper;
    private final ArBoxOperationMapper boxOperationMapper;
    private final ArHandoverMapper handoverMapper;
    private final ArchiveLifecycleService lifecycleService;
    private final SysAdminService sysAdminService;
    private final ShelfService shelfService;
    private final AccountingSystemPort accounting;
    private final ArchiveCarrierService carrierService;

    /**
     * 装盒/换盒：同步写入 {@code op_archive.box_id} 与盒子卷数。
     *
     * @param archiveId 档案卷ID
     * @param boxId     档案盒ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void bindToBox(Long archiveId, Long boxId) {
        bindToBox(archiveId, boxId, null);
    }

    /**
     * 装盒/换盒（带原因）。
     *
     * <p>SHELVED 阶段的换盒额外校验：借出中禁止、旧盒已封禁止、目标盒未封且库位有效、容量未满。
     * ARCHIVING 阶段的首次入盒保持原有语义，由 {@code shelve} 内部调用。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void bindToBox(Long archiveId, Long boxId, String reason) {
        OpArchive a = requireArchive(archiveId);
        if ("ELECTRONIC".equals(a.getCarrierType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子载体无实体件，不能装盒或换盒");
        }
        String stage = a.getLifecycleStage();
        if (ArchiveLifecycleService.IN_USE.equals(stage)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该卷借出中，不能换盒");
        }
        boolean shelved = ArchiveLifecycleService.SHELVED.equals(stage);
        ArArchiveBox b = boxMapper.selectById(boxId);
        if (b == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        if ("SEALED".equals(b.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标盒已封盒，不可换入：" + b.getBoxNo());
        }
        if ("DESTROYED".equals(b.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已销毁，不得再装入：" + b.getBoxNo());
        }
        ArShelf shelf = requireShelf(b);
        if (shelved && shelf.getCapacity() != null) {
            int volume = b.getVolumeCount() == null ? 0 : b.getVolumeCount();
            if (volume >= shelf.getCapacity()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "目标盒已满，不可换入：" + b.getBoxNo());
            }
        }
        b.setShelfId(shelf.getId());
        b.setShelfCode(shelf.getShelfCode());
        if (boxId.equals(a.getBoxId())) {
            carrierService.syncOriginalBox(archiveId, boxId);
            return; // 幂等
        }

        // 从旧盒移出：旧盒计数 -1；SHELVED 阶段旧盒已封则拒绝
        if (a.getBoxId() != null && !a.getBoxId().equals(boxId)) {
            ArArchiveBox old = boxMapper.selectById(a.getBoxId());
            if (old != null) {
                if (shelved && "SEALED".equals(old.getStatus())) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已封盒，请先拆封：" + old.getBoxNo());
                }
                int n = old.getVolumeCount() == null ? 0 : old.getVolumeCount();
                old.setVolumeCount(Math.max(0, n - 1));
                boxMapper.updateById(old);
                record(archiveId, old.getId(), "UNBIND", old.getShelfCode(), a.getBoxId(),
                        shelved ? "换盒移出：" + boxRemark(reason) : null);
            }
        }
        a.setBoxId(boxId);
        archiveMapper.updateById(a);
        int n = b.getVolumeCount() == null ? 0 : b.getVolumeCount();
        b.setVolumeCount(n + 1);
        boxMapper.updateById(b);

        record(archiveId, boxId, "BIND", shelf.getShelfCode(), null,
                shelved ? "换盒移入：" + boxRemark(reason) : reason);
        carrierService.syncOriginalBox(archiveId, boxId);
        log.info("[装箱] 档案 {} 装入盒 {} 货架 {}", a.getArchiveNo(), b.getBoxNo(), shelf.getShelfCode());
    }

    /** 出盒（装订/借阅时从盒取出，保留货架号快照）。 */
    @Transactional(rollbackFor = Exception.class)
    public void unbindFromBox(Long archiveId) {
        unbindFromBox(archiveId, null);
    }

    /**
     * 出盒（带原因）。
     *
     * <p>SHELVED 阶段要求：无未归还借阅、盒未封。阶段保持 SHELVED，位置卡显示未装盒。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void unbindFromBox(Long archiveId, String reason) {
        OpArchive a = requireArchive(archiveId);
        if (a.getBoxId() == null) return;
        ArArchiveBox b = boxMapper.selectById(a.getBoxId());
        if (ArchiveLifecycleService.SHELVED.equals(a.getLifecycleStage())) {
            if (hasOutstandingBorrow(archiveId)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "该卷有未归还借阅，不能出盒");
            }
            if (b != null && "SEALED".equals(b.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已封盒，请先拆封：" + b.getBoxNo());
            }
        }
        if (b != null) {
            int n = b.getVolumeCount() == null ? 0 : b.getVolumeCount();
            b.setVolumeCount(Math.max(0, n - 1));
            boxMapper.updateById(b);
            record(archiveId, b.getId(), "UNBIND", b.getShelfCode(), a.getBoxId(), reason);
        }
        archiveMapper.update(null, new UpdateWrapper<OpArchive>()
                .eq("id", archiveId)
                .set("box_id", null));
        a.setBoxId(null);
        carrierService.syncOriginalBox(archiveId, null);
    }

    /** 对卷当前所在盒封盒。 */
    @Transactional(rollbackFor = Exception.class)
    public void sealCurrentBox(Long archiveId) {
        OpArchive a = requireArchive(archiveId);
        if (a.getBoxId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该卷未装盒，无法封盒");
        }
        sealBox(a.getBoxId(), "按卷封盒：" + a.getArchiveNo());
    }

    /** 封盒（盒状态 OPEN → SEALED，不得再装卷）。 */
    @Transactional(rollbackFor = Exception.class)
    public void sealBox(Long boxId) {
        sealBox(boxId, null);
    }

    /** 封盒（带原因）；条件更新防止并发重复封盒。 */
    @Transactional(rollbackFor = Exception.class)
    public void sealBox(Long boxId, String reason) {
        ArArchiveBox b = boxMapper.selectById(boxId);
        if (b == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        if ("DESTROYED".equals(b.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已销毁，不能封盒：" + b.getBoxNo());
        }
        if ("SEALED".equals(b.getStatus())) return;
        int volume = b.getVolumeCount() == null ? 0 : b.getVolumeCount();
        if (volume <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "空盒不能封盒：" + b.getBoxNo());
        }
        int rows = boxMapper.update(null, new UpdateWrapper<ArArchiveBox>()
                .eq("id", boxId)
                .eq("status", "OPEN")
                .set("status", "SEALED")
                .set("sealed_at", LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盒状态已变化，请刷新后重试");
        }
        b.setStatus("SEALED");
        b.setSealedAt(LocalDateTime.now());
        recordOperation(b, "SEAL", b.getShelfId(), b.getShelfCode(), b.getShelfId(), b.getShelfCode(), reason);
        recordSealForVolumes(b, "SEAL", reason);
        log.info("[封盒] 盒 {} 已封", b.getBoxNo());
    }

    /** 拆封：仅管理员/安全保密员或持有拆封权限，必须填写原因（≥5 字）。 */
    @Transactional(rollbackFor = Exception.class)
    public void unsealBox(Long boxId, String reason) {
        assertUnsealPermission();
        if (reason == null || reason.trim().length() < 5) {
            throw new BizException(ErrorCode.PARAM_INVALID, "拆封必须填写原因（至少 5 个字）");
        }
        ArArchiveBox b = boxMapper.selectById(boxId);
        if (b == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        if (!"SEALED".equals(b.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该盒未封盒，无需拆封：" + b.getBoxNo());
        }
        int rows = boxMapper.update(null, new UpdateWrapper<ArArchiveBox>()
                .eq("id", boxId)
                .eq("status", "SEALED")
                .set("status", "OPEN")
                .set("sealed_at", null));
        if (rows == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盒状态已变化，请刷新后重试");
        }
        b.setStatus("OPEN");
        b.setSealedAt(null);
        recordOperation(b, "UNSEAL", b.getShelfId(), b.getShelfCode(), b.getShelfId(), b.getShelfCode(), reason);
        recordSealForVolumes(b, "UNSEAL", reason);
        notifyArchivist("档案盒已拆封",
                "档案盒 " + b.getBoxNo() + " 已被拆封，原因：" + reason.trim());
        log.info("[拆封] 盒 {} 已拆封，原因：{}", b.getBoxNo(), reason);
    }

    /**
     * 封/拆封虽是盒级动作，但卷的「装箱入柜留痕」也必须看得到：
     * 给盒内每卷补一条卷级 SEAL/UNSEAL 留痕。盒级留痕仍写 {@code ar_box_operation}，
     * 两边各自可查、互不替代（只看 ar_boxing 的留痕区否则永远缺封盒这一步）。
     */
    private void recordSealForVolumes(ArArchiveBox box, String action, String reason) {
        List<OpArchive> volumes = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getBoxId, box.getId())
                .eq(OpArchive::getDelFlag, 0));
        for (OpArchive volume : volumes) {
            record(volume.getId(), box.getId(), action, box.getShelfCode(), null, reason);
        }
    }

    /** 整盒移库：维护新旧库位 used_count，盒内卷随盒位置变化。 */
    @Transactional(rollbackFor = Exception.class)
    public void moveBox(Long boxId, Long shelfId, String reason) {
        ArArchiveBox b = boxMapper.selectById(boxId);
        if (b == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        if ("DESTROYED".equals(b.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已销毁，不能移库：" + b.getBoxNo());
        }
        if (shelfId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择目标库位");
        }
        if (shelfId.equals(b.getShelfId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标库位与当前库位相同");
        }
        ArShelf target = shelfMapper.selectById(shelfId);
        if (target == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标库位不存在：" + shelfId);
        }
        if ("DISABLED".equals(target.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标库位已停用：" + target.getShelfCode());
        }
        int used = target.getUsedCount() == null ? 0 : target.getUsedCount();
        if (target.getCapacity() != null && used >= target.getCapacity()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标库位已满：" + target.getShelfCode());
        }
        ArShelf old = b.getShelfId() == null ? null : shelfMapper.selectById(b.getShelfId());
        b.setShelfId(target.getId());
        b.setShelfCode(target.getShelfCode());
        boxMapper.updateById(b);
        if (old != null) {
            old.setUsedCount(Math.max(0, (old.getUsedCount() == null ? 0 : old.getUsedCount()) - 1));
            shelfMapper.updateById(old);
        }
        target.setUsedCount(used + 1);
        shelfMapper.updateById(target);
        recordOperation(b, "MOVE", old == null ? null : old.getId(), old == null ? null : old.getShelfCode(),
                target.getId(), target.getShelfCode(), reason);
        log.info("[移库] 盒 {} 从 {} 移至 {}", b.getBoxNo(),
                old == null ? "-" : old.getShelfCode(), target.getShelfCode());
    }

    /** 盒内卷清单（纸质原件案卷 + 盒内纸质副本载体件，计数口径一致）。 */
    public List<OpArchive> listBoxVolumes(Long boxId) {
        ArArchiveBox box = boxMapper.selectById(boxId);
        if (box == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        List<OpArchive> list = new ArrayList<>(archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getBoxId, boxId)
                .orderByAsc(OpArchive::getArchiveNo)));
        List<ArchiveCarrier> copies = carrierService.listPrintCopiesInBox(boxId);
        if (!copies.isEmpty()) {
            Set<Long> archiveIds = copies.stream().map(ArchiveCarrier::getArchiveId)
                    .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
            Map<Long, OpArchive> archives = archiveIds.isEmpty() ? Map.of()
                    : archiveMapper.selectBatchIds(archiveIds).stream()
                            .collect(Collectors.toMap(OpArchive::getId, archive -> archive));
            for (ArchiveCarrier copy : copies) {
                OpArchive archive = archives.get(copy.getArchiveId());
                if (archive == null
                        || list.stream().anyMatch(row -> row.getId().equals(archive.getId()))) {
                    continue;
                }
                archive.setCarrierId(copy.getId());
                archive.setCarrierRole(copy.getCarrierRole());
                list.add(archive);
            }
            list.sort(Comparator.comparing(OpArchive::getArchiveNo, Comparator.nullsLast(String::compareTo)));
        }
        shelfService.fillArchiveLocations(list);
        return list;
    }

    /** 盒级操作台账（封/拆/移库）。 */
    public List<ArBoxOperation> boxOperations(Long boxId) {
        List<ArBoxOperation> rows = boxOperationMapper.selectList(new LambdaQueryWrapper<ArBoxOperation>()
                .eq(ArBoxOperation::getBoxId, boxId)
                .orderByDesc(ArBoxOperation::getId));
        Set<Long> operatorIds = rows.stream().map(ArBoxOperation::getOperatorId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = sysAdminService.displayNames(operatorIds);
        Set<Long> boxIds = rows.stream().map(ArBoxOperation::getBoxId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, ArArchiveBox> boxes = boxIds.isEmpty() ? Map.of()
                : boxMapper.selectBatchIds(boxIds).stream()
                        .collect(Collectors.toMap(ArArchiveBox::getId, box -> box));
        for (ArBoxOperation row : rows) {
            row.setOperatorName(row.getOperatorId() == null ? null : names.get(row.getOperatorId()));
            ArArchiveBox box = boxes.get(row.getBoxId());
            if (box != null) row.setBoxNo(box.getBoxNo());
        }
        return rows;
    }

    /**
     * 实物入柜：装盒 + 分配库位 + 推进生命周期到 SHELVED。
     *
     * <p>这是"档案册实物入柜"的完整动作——不是单独改个状态，
     * 而是把卷、盒、货架三者绑定并推进阶段，之后凭证穿透能直接给出货架号。
     */
    @Transactional(rollbackFor = Exception.class)
    public void shelve(Long archiveId, Long boxId, boolean seal) {
        OpArchive a = requireArchive(archiveId);
        String current = a.getLifecycleStage() == null ? "SUBMITTED" : a.getLifecycleStage();
        if (!ArchiveLifecycleService.ARCHIVING.equals(current)
                && !ArchiveLifecycleService.SHELVED.equals(current)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "仅归档审批后或已在架的档案可入柜，当前=" + current);
        }
        if ("ELECTRONIC".equals(a.getCarrierType())) {
            carrierService.ensureOriginal(a);
            record(archiveId, null, "SHELF", null, null, "电子载体无实体货位");
            a.setShelvedAt(LocalDateTime.now());
            archiveMapper.updateById(a);
            lifecycleService.advance(archiveId, ArchiveLifecycleService.SHELVED, "电子入柜（系统存储）");
            return;
        }
        if (boxId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "纸质档案入柜必须选择档案盒");
        }
        if (a.getBoxId() == null || !a.getBoxId().equals(boxId)) {
            bindToBox(archiveId, boxId);
        }
        ArArchiveBox b = boxMapper.selectById(boxId);
        String shelfCode = b == null ? null : b.getShelfCode();
        if (seal && b != null && !"SEALED".equals(b.getStatus())) sealBox(boxId);
        record(archiveId, boxId, "SHELF", shelfCode, null, null);
        a.setShelvedAt(LocalDateTime.now());
        archiveMapper.updateById(a);
        carrierService.syncOriginalBox(archiveId, boxId);
        lifecycleService.advance(archiveId, ArchiveLifecycleService.SHELVED,
                "实物入柜 盒=" + (b == null ? boxId : b.getBoxNo()) + " 货架=" + shelfCode);
    }

    /** 取件定位：只取真实库位货架号，与凭证穿透、生命周期定位端点同口径。 */
    public String shelfCodeOf(Long archiveId) {
        Object shelfCode = shelfService.locationOf(archiveId).get("shelfCode");
        return shelfCode == null ? null : shelfCode.toString();
    }

    /** 借出离架留痕，保留盒位绑定与卷数，归还时回原盒。 */
    @Transactional(rollbackFor = Exception.class)
    public void recordBorrowed(Long archiveId, Long boxId, String shelfCode) {
        record(archiveId, boxId, "BORROW", shelfCode, null, null);
    }

    /** 归还回架留痕。 */
    @Transactional(rollbackFor = Exception.class)
    public void recordReturned(Long archiveId, Long boxId, String shelfCode) {
        record(archiveId, boxId, "RETURN", shelfCode, null, null);
    }

    /** 装箱动作历史。 */
    public List<ArBoxing> history(Long archiveId) {
        List<ArBoxing> rows = boxingMapper.selectList(Wrappers.<ArBoxing>lambdaQuery()
                .eq(ArBoxing::getArchiveId, archiveId)
                .orderByDesc(ArBoxing::getId));
        Set<Long> operatorIds = new HashSet<>();
        Set<Long> boxIds = new HashSet<>();
        for (ArBoxing row : rows) {
            if (row.getOperatorId() != null) operatorIds.add(row.getOperatorId());
            if (row.getBoxId() != null) boxIds.add(row.getBoxId());
            if (row.getFromBoxId() != null) boxIds.add(row.getFromBoxId());
        }
        Map<Long, String> operatorNames = sysAdminService.displayNames(operatorIds);
        Map<Long, ArArchiveBox> boxes = boxIds.isEmpty() ? Map.of()
                : boxMapper.selectBatchIds(boxIds).stream()
                        .collect(Collectors.toMap(ArArchiveBox::getId, box -> box));
        for (ArBoxing row : rows) {
            row.setOperatorName(row.getOperatorId() == null ? null : operatorNames.get(row.getOperatorId()));
            ArArchiveBox box = row.getBoxId() == null ? null : boxes.get(row.getBoxId());
            if (box != null) row.setBoxNo(box.getBoxNo());
            ArArchiveBox fromBox = row.getFromBoxId() == null ? null : boxes.get(row.getFromBoxId());
            if (fromBox != null) row.setFromBoxNo(fromBox.getBoxNo());
        }
        return rows;
    }

    private boolean hasOutstandingBorrow(Long archiveId) {
        return handoverMapper.selectCount(new LambdaQueryWrapper<ArHandover>()
                .eq(ArHandover::getArchiveId, archiveId)
                .eq(ArHandover::getAction, "BORROW")
                .in(ArHandover::getStatus, "PENDING", "APPROVED", "OVERDUE")) > 0;
    }

    private void assertUnsealPermission() {
        LoginUser user = UserContext.getRequired();
        Set<String> roles = user.getRoles() == null ? Set.of() : user.getRoles();
        boolean roleOk = user.isAdmin() || roles.contains("ADMIN") || roles.contains("SECURITY_OFFICER");
        if (!roleOk && !user.hasPerm("compliance:archive:unseal")) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅管理员或安全保密员可拆封");
        }
    }

    private void notifyArchivist(String title, String content) {
        try {
            Long tenantId = TenantContext.getTenantId();
            List<Long> targets = accounting.listUserIdsByRole(tenantId, "ARCHIVE_CLERK");
            if (targets != null && !targets.isEmpty()) {
                accounting.notify(tenantId, targets, title, content);
            }
        } catch (Exception ex) {
            log.warn("[盒位操作] 站内信通知失败：{}", title, ex);
        }
    }

    private void record(Long archiveId, Long boxId, String action, String shelfCode,
                        Long fromBoxId, String remark) {
        ArBoxing row = new ArBoxing();
        row.setArchiveId(archiveId);
        row.setBoxId(boxId);
        row.setAction(action);
        row.setShelfCode(shelfCode);
        row.setFromBoxId(fromBoxId);
        row.setOperatorId(UserContext.get() == null ? null : UserContext.get().getUserId());
        row.setActedAt(LocalDateTime.now());
        row.setRemark(remark);
        boxingMapper.insert(row);
    }

    private void recordOperation(ArArchiveBox box, String action, Long fromShelfId, String fromShelfCode,
                                 Long toShelfId, String toShelfCode, String reason) {
        ArBoxOperation row = new ArBoxOperation();
        row.setBoxId(box.getId());
        row.setBoxNo(box.getBoxNo());
        row.setAction(action);
        row.setFromShelfId(fromShelfId);
        row.setFromShelfCode(fromShelfCode);
        row.setToShelfId(toShelfId);
        row.setToShelfCode(toShelfCode);
        row.setReason(reason);
        row.setOperatorId(UserContext.get() == null ? null : UserContext.get().getUserId());
        row.setActedAt(LocalDateTime.now());
        boxOperationMapper.insert(row);
    }

    private String boxRemark(String reason) {
        return reason == null || reason.isBlank() ? "未填写原因" : reason.trim();
    }

    private ArShelf requireShelf(ArArchiveBox box) {
        ArShelf shelf = box.getShelfId() == null ? null : shelfMapper.selectById(box.getShelfId());
        if (shelf == null && box.getShelfCode() != null && !box.getShelfCode().isBlank()) {
            shelf = ArchiveDatabaseDialect.selectFirst(shelfMapper,
                    Wrappers.<ArShelf>lambdaQuery()
                            .eq(ArShelf::getShelfCode, box.getShelfCode()));
        }
        if (shelf == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒未分配有效库位，不得装盒：" + box.getBoxNo());
        }
        if ("DISABLED".equals(shelf.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "库位已停用，不得装入档案盒：" + shelf.getShelfCode());
        }
        return shelf;
    }

    private OpArchive requireArchive(Long id) {
        OpArchive a = archiveMapper.selectById(id);
        if (a == null) throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + id);
        return a;
    }
}
