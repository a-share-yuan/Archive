package com.fssc.archive.lifecycle.service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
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
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArchiveCarrier;
import com.fssc.archive.lifecycle.entity.ArBoxing;
import com.fssc.archive.lifecycle.mapper.ArchiveCarrierMapper;
import com.fssc.archive.lifecycle.mapper.ArBoxingMapper;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 案卷载体件服务。
 *
 * <p>库位只属于纸质载体件：纸质原件、纸质打印副本各自可装盒；
 * 电子原件、数字化副本只登记存储与备份信息，不占实体库位。
 * 卷级 {@code op_archive.box_id} 仅镜像 PAPER / ORIGINAL，既有取件链路不改。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveCarrierService {

    private final ArchiveCarrierMapper carrierMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArArchiveBoxMapper boxMapper;
    private final ArShelfMapper shelfMapper;
    private final ArBoxingMapper boxingMapper;

    /** 载体件清单（含盒、库位读侧回填）；缺失原件时按卷载体补齐。 */
    public List<ArchiveCarrier> list(Long archiveId) {
        OpArchive archive = requireArchive(archiveId);
        ensureOriginal(archive);
        List<ArchiveCarrier> rows = carrierMapper.selectList(Wrappers.<ArchiveCarrier>lambdaQuery()
                .eq(ArchiveCarrier::getArchiveId, archiveId)
                .orderByAsc(ArchiveCarrier::getCarrierType)
                .orderByAsc(ArchiveCarrier::getId));
        fillLocations(rows);
        return rows;
    }

    /**
     * 保障原件载体件存在且与卷的载体类型一致。
     *
     * <p>建档、入柜、装盒都调用本方法；历史数据由 V2.8.0 回填，
     * 这里只做幂等兜底，不重复计数。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier ensureOriginal(OpArchive archive) {
        String type = normalizeType(archive.getCarrierType());
        ArchiveCarrier existing = select(archive.getId(), type, ArchiveCarrier.ORIGINAL);
        if (existing != null) {
            if (ArchiveCarrier.WITHDRAWN.equals(existing.getStatus())) {
                existing.setStatus(ArchiveCarrier.ACTIVE);
                existing.setUpdateTime(LocalDateTime.now());
                carrierMapper.updateById(existing);
            }
            if (ArchiveCarrier.PAPER.equals(type)
                    && !Objects.equals(existing.getBoxId(), archive.getBoxId())) {
                if (archive.getBoxId() == null) {
                    clearCarrierBox(existing);
                } else {
                    existing.setBoxId(archive.getBoxId());
                    existing.setUpdateTime(LocalDateTime.now());
                    carrierMapper.updateById(existing);
                }
            }
            return existing;
        }
        ArchiveCarrier row = new ArchiveCarrier();
        row.setArchiveId(archive.getId());
        row.setCarrierType(type);
        row.setCarrierRole(ArchiveCarrier.ORIGINAL);
        if (ArchiveCarrier.PAPER.equals(type)) {
            row.setBoxId(archive.getBoxId());
        } else {
            row.setStorageSystem("本系统电子档案库");
        }
        row.setStatus(ArchiveCarrier.ACTIVE);
        row.setCreateBy(userId());
        row.setCreateTime(LocalDateTime.now());
        row.setUpdateTime(LocalDateTime.now());
        carrierMapper.insert(row);
        return row;
    }

    /** 卷级盒位变更后同步纸质原件载体件（不调整盒计数，计数由装盒动作维护）。 */
    @Transactional(rollbackFor = Exception.class)
    public void syncOriginalBox(Long archiveId, Long boxId) {
        OpArchive archive = requireArchive(archiveId);
        if (!ArchiveCarrier.PAPER.equals(normalizeType(archive.getCarrierType()))) {
            return;
        }
        ArchiveCarrier original = ensureOriginal(archive);
        if (!Objects.equals(original.getBoxId(), boxId)) {
            if (boxId == null) {
                clearCarrierBox(original);
            } else {
                original.setBoxId(boxId);
                original.setUpdateTime(LocalDateTime.now());
                carrierMapper.updateById(original);
            }
        }
    }

    /** 卷载体类型变更时同步原件载体件；改电子的卷不应再保留盒位。 */
    @Transactional(rollbackFor = Exception.class)
    public void retypeOriginal(Long archiveId, String carrierType) {
        OpArchive archive = requireArchive(archiveId);
        String type = normalizeType(carrierType);
        ArchiveCarrier original = carrierMapper.selectOne(Wrappers.<ArchiveCarrier>lambdaQuery()
                .eq(ArchiveCarrier::getArchiveId, archiveId)
                .eq(ArchiveCarrier::getCarrierRole, ArchiveCarrier.ORIGINAL));
        if (original == null) {
            original = ensureOriginal(archive);
        }
        original.setCarrierType(type);
        if (ArchiveCarrier.PAPER.equals(type)) {
            original.setBoxId(archive.getBoxId());
        } else {
            original.setBoxId(null);
            original.setStorageSystem(blank(original.getStorageSystem()) ? "本系统电子档案库" : original.getStorageSystem());
        }
        original.setUpdateTime(LocalDateTime.now());
        carrierMapper.updateById(original);
        if (original.getBoxId() == null) {
            clearCarrierBox(original);
        }
    }

    /**
     * 为案卷登记纸质副本（电子卷的打印件、纸质卷的另存件）。
     * 允许先登记位置、后装盒；装盒时按现有盒容量与封盒规则校验。
     */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier addPaperCopy(Long archiveId, Long boxId, String remark) {
        OpArchive archive = requireArchive(archiveId);
        assertCarrierMutable(archive, true);
        ArchiveCarrier original = ensureOriginal(archive);
        ArchiveCarrier copy = select(archiveId, ArchiveCarrier.PAPER, ArchiveCarrier.PRINT_COPY);
        if (copy == null) {
            copy = new ArchiveCarrier();
            copy.setArchiveId(archiveId);
            copy.setCarrierType(ArchiveCarrier.PAPER);
            copy.setCarrierRole(ArchiveCarrier.PRINT_COPY);
            copy.setLinkedCarrierId(original.getId());
            copy.setStatus(ArchiveCarrier.ACTIVE);
            copy.setRemark(clean(remark));
            copy.setCreateBy(userId());
            copy.setCreateTime(LocalDateTime.now());
            copy.setUpdateTime(LocalDateTime.now());
            try {
                carrierMapper.insert(copy);
            } catch (DuplicateKeyException e) {
                throw new BizException(ErrorCode.PARAM_INVALID, "该卷已登记纸质副本，请刷新后直接维护盒位");
            }
        } else {
            if (ArchiveCarrier.ACTIVE.equals(copy.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "该卷已登记纸质副本，请直接维护盒位");
            }
            copy.setStatus(ArchiveCarrier.ACTIVE);
            copy.setLinkedCarrierId(original.getId());
            copy.setRemark(clean(remark));
            copy.setUpdateTime(LocalDateTime.now());
            carrierMapper.updateById(copy);
        }
        if (boxId != null) {
            bindPaperToBox(copy, boxId, remark);
        }
        fillLocations(List.of(copy));
        return copy;
    }

    /** 为纸质卷登记数字化副本（情形 C）；存储系统与存储路径至少填一项。 */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier addElectronicCopy(Long archiveId, String storageSystem, String storagePath,
                                            String backupMediaNo, String backupCycle, String remark) {
        OpArchive archive = requireArchive(archiveId);
        if (!ArchiveCarrier.PAPER.equals(normalizeType(archive.getCarrierType()))) {
            throw new BizException(ErrorCode.PARAM_INVALID, "仅纸质载体案卷需要登记数字化副本");
        }
        assertCarrierMutable(archive, false);
        if (blank(storageSystem) && blank(storagePath)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写数字化副本的存储系统或存储路径");
        }
        ArchiveCarrier original = ensureOriginal(archive);
        ArchiveCarrier copy = select(archiveId, ArchiveCarrier.ELECTRONIC, ArchiveCarrier.DIGITIZED_COPY);
        if (copy == null) {
            copy = new ArchiveCarrier();
            copy.setArchiveId(archiveId);
            copy.setCarrierType(ArchiveCarrier.ELECTRONIC);
            copy.setCarrierRole(ArchiveCarrier.DIGITIZED_COPY);
            copy.setLinkedCarrierId(original.getId());
            copy.setStatus(ArchiveCarrier.ACTIVE);
            copy.setCreateBy(userId());
            copy.setCreateTime(LocalDateTime.now());
        } else if (ArchiveCarrier.ACTIVE.equals(copy.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该纸质卷已登记数字化副本，请直接维护存储信息");
        } else {
            copy.setStatus(ArchiveCarrier.ACTIVE);
            copy.setLinkedCarrierId(original.getId());
        }
        copy.setStorageSystem(clean(storageSystem));
        copy.setStoragePath(clean(storagePath));
        copy.setBackupMediaNo(clean(backupMediaNo));
        copy.setBackupCycle(clean(backupCycle));
        copy.setRemark(clean(remark));
        copy.setUpdateTime(LocalDateTime.now());
        if (copy.getId() == null) {
            try {
                carrierMapper.insert(copy);
            } catch (DuplicateKeyException e) {
                throw new BizException(ErrorCode.PARAM_INVALID, "该卷已登记数字化副本，请刷新后直接维护存储信息");
            }
        } else {
            carrierMapper.updateById(copy);
        }
        return copy;
    }

    /** 维护电子载体件的存储与备份信息（复用操作审计留痕）。 */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier updateStorage(Long carrierId, String storageSystem, String storagePath,
                                        String backupMediaNo, String backupCycle) {
        ArchiveCarrier carrier = requireCarrier(carrierId);
        if (!ArchiveCarrier.ELECTRONIC.equals(carrier.getCarrierType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "纸质载体不登记电子存储信息");
        }
        assertCarrierMutable(requireArchive(carrier.getArchiveId()), false);
        if (ArchiveCarrier.WITHDRAWN.equals(carrier.getStatus())
                || ArchiveCarrier.DISPOSED.equals(carrier.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已撤销或已销毁的载体件不能维护存储信息");
        }
        if (blank(storageSystem) && blank(storagePath)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写存储系统或存储路径");
        }
        carrier.setStorageSystem(clean(storageSystem));
        carrier.setStoragePath(clean(storagePath));
        carrier.setBackupMediaNo(clean(backupMediaNo));
        carrier.setBackupCycle(clean(backupCycle));
        carrier.setUpdateTime(LocalDateTime.now());
        carrierMapper.updateById(carrier);
        return carrier;
    }

    /** 纸质载体装盒/换盒（原件与副本共用；原件同时镜像卷级盒位）。 */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier bindBox(Long carrierId, Long boxId, String reason) {
        ArchiveCarrier carrier = requireCarrier(carrierId);
        assertPaperActive(carrier);
        assertCarrierMutable(requireArchive(carrier.getArchiveId()), true);
        bindPaperToBox(carrier, boxId, reason);
        fillLocations(List.of(carrier));
        return carrier;
    }

    /** 纸质载体出盒；原件同时清空卷级盒位镜像。 */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier unbindBox(Long carrierId, String reason) {
        ArchiveCarrier carrier = requireCarrier(carrierId);
        assertPaperActive(carrier);
        assertCarrierMutable(requireArchive(carrier.getArchiveId()), true);
        unbindPaperFromBox(carrier, reason);
        return carrier;
    }

    /** 撤销副本载体件；原件不可撤销。 */
    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long carrierId, String reason) {
        ArchiveCarrier carrier = requireCarrier(carrierId);
        if (ArchiveCarrier.ORIGINAL.equals(carrier.getCarrierRole())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "原件载体件不可撤销");
        }
        if (ArchiveCarrier.WITHDRAWN.equals(carrier.getStatus())
                || ArchiveCarrier.DISPOSED.equals(carrier.getStatus())) {
            return;
        }
        assertCarrierMutable(requireArchive(carrier.getArchiveId()),
                ArchiveCarrier.PAPER.equals(carrier.getCarrierType()));
        if (carrier.getBoxId() != null) {
            unbindPaperFromBox(carrier, reason);
        }
        carrier.setStatus(ArchiveCarrier.WITHDRAWN);
        carrier.setRemark(appendRemark(carrier.getRemark(), reason));
        carrier.setUpdateTime(LocalDateTime.now());
        carrierMapper.updateById(carrier);
    }

    /**
     * 确认历史迁移生成的副本真实存在。
     *
     * <p>迁移行自带“请核实…可撤销”备注，本节以人工核实结论覆盖该备注；
     * 已撤销/已销毁的行不允许确认。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveCarrier confirm(Long carrierId, String note) {
        ArchiveCarrier carrier = requireCarrier(carrierId);
        if (ArchiveCarrier.ORIGINAL.equals(carrier.getCarrierRole())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "原件载体件无需确认");
        }
        if (ArchiveCarrier.WITHDRAWN.equals(carrier.getStatus())
                || ArchiveCarrier.DISPOSED.equals(carrier.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已撤销或已销毁的载体件不能确认");
        }
        assertCarrierMutable(requireArchive(carrier.getArchiveId()), false);
        carrier.setStatus(ArchiveCarrier.ACTIVE);
        carrier.setRemark(blank(note) ? "已核实载体件真实存在" : "已核实载体件真实存在：" + note.trim());
        carrier.setUpdateTime(LocalDateTime.now());
        carrierMapper.updateById(carrier);
        return carrier;
    }

    /**
     * 随卷销毁全部载体件（由生命周期 DISPOSED 跃迁调用）。
     *
     * <p>销毁是卷级终态：纸质件出盒并回收盒卷数（不受封盒闸限制），
     * 电子件保留存储信息供审计，状态统一置为 {@link ArchiveCarrier#DISPOSED}。
     * 销毁清册/监销回执仍按卷口径，不拆分载体件审批。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void disposeAll(Long archiveId, String reason) {
        List<ArchiveCarrier> rows = carrierMapper.selectList(Wrappers.<ArchiveCarrier>lambdaQuery()
                .eq(ArchiveCarrier::getArchiveId, archiveId));
        for (ArchiveCarrier carrier : rows) {
            if (ArchiveCarrier.DISPOSED.equals(carrier.getStatus())) {
                continue;
            }
            if (ArchiveCarrier.PAPER.equals(carrier.getCarrierType()) && carrier.getBoxId() != null) {
                ArArchiveBox box = boxMapper.selectById(carrier.getBoxId());
                if (box != null) {
                    decrementBoxCount(box.getId());
                    record(archiveId, box.getId(), "UNBIND", box.getShelfCode(), carrier.getBoxId(),
                            "随卷销毁出盒：" + boxRemark(reason));
                }
                carrier.setBoxId(null);
                clearCarrierBox(carrier);
            }
            carrier.setStatus(ArchiveCarrier.DISPOSED);
            String tail = "随卷销毁" + (blank(reason) ? "" : "：" + reason.trim());
            carrier.setRemark(blank(carrier.getRemark()) ? tail : carrier.getRemark() + "；" + tail);
            carrier.setUpdateTime(LocalDateTime.now());
            carrierMapper.updateById(carrier);
        }
        mirrorOriginalBox(archiveId, null);
    }

    /** 盒内纸质副本（供盒详情清单与计数核对）。 */
    public List<ArchiveCarrier> listPrintCopiesInBox(Long boxId) {
        return carrierMapper.selectList(Wrappers.<ArchiveCarrier>lambdaQuery()
                .eq(ArchiveCarrier::getBoxId, boxId)
                .eq(ArchiveCarrier::getCarrierType, ArchiveCarrier.PAPER)
                .eq(ArchiveCarrier::getCarrierRole, ArchiveCarrier.PRINT_COPY)
                .ne(ArchiveCarrier::getStatus, ArchiveCarrier.WITHDRAWN)
                .orderByAsc(ArchiveCarrier::getId));
    }

    /** 是否已登记未撤销的副本载体件（改卷载体类型前校验）。 */
    public boolean hasActiveSecondary(Long archiveId) {
        Long count = carrierMapper.selectCount(Wrappers.<ArchiveCarrier>lambdaQuery()
                .eq(ArchiveCarrier::getArchiveId, archiveId)
                .ne(ArchiveCarrier::getCarrierRole, ArchiveCarrier.ORIGINAL)
                .ne(ArchiveCarrier::getStatus, ArchiveCarrier.WITHDRAWN));
        return count != null && count > 0;
    }

    private void bindPaperToBox(ArchiveCarrier carrier, Long boxId, String reason) {
        if (boxId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择档案盒");
        }
        if (boxId.equals(carrier.getBoxId())) {
            return;
        }
        ArArchiveBox box = requireBindableBox(boxId);
        if (carrier.getBoxId() != null) {
            ArArchiveBox old = boxMapper.selectById(carrier.getBoxId());
            if (old != null) {
                decrementBoxCount(old.getId());
                record(carrier.getArchiveId(), old.getId(), "UNBIND", old.getShelfCode(), carrier.getBoxId(),
                        "纸质副本换盒移出：" + boxRemark(reason));
            }
        }
        carrier.setBoxId(boxId);
        carrier.setUpdateTime(LocalDateTime.now());
        carrierMapper.updateById(carrier);
        incrementBoxCount(box.getId());
        record(carrier.getArchiveId(), boxId, "BIND", box.getShelfCode(), null,
                "纸质副本装盒：" + boxRemark(reason));
        if (ArchiveCarrier.ORIGINAL.equals(carrier.getCarrierRole())) {
            mirrorOriginalBox(carrier.getArchiveId(), boxId);
        }
    }

    private void unbindPaperFromBox(ArchiveCarrier carrier, String reason) {
        if (carrier.getBoxId() == null) {
            return;
        }
        ArArchiveBox box = boxMapper.selectById(carrier.getBoxId());
        if (box != null) {
            if ("DESTROYED".equals(box.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已销毁，不能调整盒内载体：" + box.getBoxNo());
            }
            OpArchive archive = archiveMapper.selectById(carrier.getArchiveId());
            if (archive != null && ArchiveLifecycleService.SHELVED.equals(archive.getLifecycleStage())
                    && "SEALED".equals(box.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已封盒，请先拆封：" + box.getBoxNo());
            }
            decrementBoxCount(box.getId());
            record(carrier.getArchiveId(), box.getId(), "UNBIND", box.getShelfCode(), carrier.getBoxId(), reason);
        }
        carrier.setBoxId(null);
        clearCarrierBox(carrier);
        if (ArchiveCarrier.ORIGINAL.equals(carrier.getCarrierRole())) {
            mirrorOriginalBox(carrier.getArchiveId(), null);
        }
    }

    /**
     * 盒卷数的原子增减：并发装盒/出盒以单条 UPDATE 结算，避免读-改-写互相覆盖。
     * 口径为“盒内纸质载体件数”（原件与纸质副本各计一件），下限钳到 0。
     */
    private void incrementBoxCount(Long boxId) {
        boxMapper.update(null, Wrappers.<ArArchiveBox>lambdaUpdate()
                .eq(ArArchiveBox::getId, boxId)
                .setSql("volume_count = COALESCE(volume_count, 0) + 1"));
    }

    private void decrementBoxCount(Long boxId) {
        boxMapper.update(null, Wrappers.<ArArchiveBox>lambdaUpdate()
                .eq(ArArchiveBox::getId, boxId)
                .setSql("volume_count = CASE WHEN COALESCE(volume_count, 0) > 0 "
                        + "THEN COALESCE(volume_count, 0) - 1 ELSE 0 END"));
    }

    /**
     * 载体构成变更的阶段闸：销毁流程/已销毁的卷一律冻结；
     * 纸质实物操作在借出期间（实物不在库）同样禁止。
     */
    private void assertCarrierMutable(OpArchive archive, boolean physical) {
        String stage = archive.getLifecycleStage();
        if (ArchiveLifecycleService.DISPOSING.equals(stage)
                || ArchiveLifecycleService.DISPOSED.equals(stage)
                || "DISPOSED".equals(archive.getArchiveStatus())
                || "DESTROYED".equals(archive.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "销毁流程中或已销毁的档案不能变更载体构成");
        }
        if (physical && ArchiveLifecycleService.IN_USE.equals(stage)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案利用中（实物借出），请先归还后再调整纸质载体");
        }
    }

    private ArArchiveBox requireBindableBox(Long boxId) {
        ArArchiveBox box = boxMapper.selectById(boxId);
        if (box == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        }
        if ("SEALED".equals(box.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标盒已封盒，不可装入：" + box.getBoxNo());
        }
        if ("DESTROYED".equals(box.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒已销毁，不得再装入：" + box.getBoxNo());
        }
        ArShelf shelf = resolveShelf(box);
        if (shelf == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒未分配有效库位，不得装盒：" + box.getBoxNo());
        }
        if ("DISABLED".equals(shelf.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "库位已停用，不得装入档案盒：" + shelf.getShelfCode());
        }
        if (shelf.getCapacity() != null
                && (box.getVolumeCount() == null ? 0 : box.getVolumeCount()) >= shelf.getCapacity()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "目标盒已满，不可装入：" + box.getBoxNo());
        }
        return box;
    }

    private ArShelf resolveShelf(ArArchiveBox box) {
        ArShelf shelf = box.getShelfId() == null ? null : shelfMapper.selectById(box.getShelfId());
        if (shelf == null && !blank(box.getShelfCode())) {
            shelf = ArchiveDatabaseDialect.selectFirst(shelfMapper,
                    Wrappers.<ArShelf>lambdaQuery().eq(ArShelf::getShelfCode, box.getShelfCode()));
        }
        return shelf;
    }

    private void fillLocations(List<ArchiveCarrier> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Set<Long> boxIds = new HashSet<>();
        for (ArchiveCarrier row : rows) {
            if (row.getBoxId() != null) {
                boxIds.add(row.getBoxId());
            }
        }
        Map<Long, ArArchiveBox> boxes = new HashMap<>();
        if (!boxIds.isEmpty()) {
            for (ArArchiveBox box : boxMapper.selectList(Wrappers.<ArArchiveBox>lambdaQuery()
                    .in(ArArchiveBox::getId, boxIds))) {
                boxes.put(box.getId(), box);
            }
        }
        Set<Long> shelfIds = new HashSet<>();
        Set<String> shelfCodes = new HashSet<>();
        for (ArArchiveBox box : boxes.values()) {
            if (box.getShelfId() != null) {
                shelfIds.add(box.getShelfId());
            }
            if (!blank(box.getShelfCode())) {
                shelfCodes.add(box.getShelfCode());
            }
        }
        Map<Long, ArShelf> shelvesById = new HashMap<>();
        Map<String, ArShelf> shelvesByCode = new HashMap<>();
        if (!shelfIds.isEmpty() || !shelfCodes.isEmpty()) {
            LambdaQueryWrapper<ArShelf> qw = new LambdaQueryWrapper<>();
            qw.and(w -> {
                if (!shelfIds.isEmpty()) {
                    w.in(ArShelf::getId, shelfIds);
                }
                if (!shelfCodes.isEmpty()) {
                    if (!shelfIds.isEmpty()) {
                        w.or();
                    }
                    w.in(ArShelf::getShelfCode, shelfCodes);
                }
            });
            for (ArShelf shelf : shelfMapper.selectList(qw)) {
                shelvesById.put(shelf.getId(), shelf);
                if (shelf.getShelfCode() != null) {
                    shelvesByCode.put(shelf.getShelfCode(), shelf);
                }
            }
        }
        for (ArchiveCarrier row : rows) {
            ArArchiveBox box = boxes.get(row.getBoxId());
            if (box == null) {
                continue;
            }
            row.setBoxNo(box.getBoxNo());
            ArShelf shelf = box.getShelfId() == null ? null : shelvesById.get(box.getShelfId());
            if (shelf == null && !blank(box.getShelfCode())) {
                shelf = shelvesByCode.get(box.getShelfCode());
            }
            if (shelf != null) {
                row.setShelfId(shelf.getId());
                row.setShelfCode(shelf.getShelfCode());
                row.setAreaName(shelf.getAreaName());
                row.setRowNo(shelf.getRowNo());
                row.setColNo(shelf.getColNo());
                row.setLayerNo(shelf.getLayerNo());
            }
        }
    }

    private void mirrorOriginalBox(Long archiveId, Long boxId) {
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null || Objects.equals(archive.getBoxId(), boxId)) {
            return;
        }
        if (boxId == null) {
            archiveMapper.update(null, new UpdateWrapper<OpArchive>()
                    .eq("id", archiveId)
                    .set("box_id", null));
            archive.setBoxId(null);
            return;
        }
        archive.setBoxId(boxId);
        archiveMapper.updateById(archive);
    }

    /**
     * 清空载体件盒位。
     * updateById 默认跳过 null 字段，出盒/销毁必须走显式 set，否则 box_id 会残留在旧盒上。
     */
    private void clearCarrierBox(ArchiveCarrier carrier) {
        carrierMapper.update(null, new UpdateWrapper<ArchiveCarrier>()
                .eq("id", carrier.getId())
                .set("box_id", null)
                .set("update_time", LocalDateTime.now()));
        carrier.setBoxId(null);
    }

    private void record(Long archiveId, Long boxId, String action, String shelfCode,
                        Long fromBoxId, String remark) {
        ArBoxing row = new ArBoxing();
        row.setArchiveId(archiveId);
        row.setBoxId(boxId);
        row.setAction(action);
        row.setShelfCode(shelfCode);
        row.setFromBoxId(fromBoxId);
        row.setOperatorId(userId());
        row.setActedAt(LocalDateTime.now());
        row.setRemark(remark);
        boxingMapper.insert(row);
    }

    private ArchiveCarrier select(Long archiveId, String type, String role) {
        return carrierMapper.selectOne(Wrappers.<ArchiveCarrier>lambdaQuery()
                .eq(ArchiveCarrier::getArchiveId, archiveId)
                .eq(ArchiveCarrier::getCarrierType, type)
                .eq(ArchiveCarrier::getCarrierRole, role));
    }

    private void assertPaperActive(ArchiveCarrier carrier) {
        if (!ArchiveCarrier.PAPER.equals(carrier.getCarrierType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子载体无实体件，不能装盒或换盒");
        }
        if (ArchiveCarrier.WITHDRAWN.equals(carrier.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已撤销的载体件不能装盒");
        }
    }

    private ArchiveCarrier requireCarrier(Long carrierId) {
        ArchiveCarrier carrier = carrierMapper.selectById(carrierId);
        if (carrier == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "载体件不存在：" + carrierId);
        }
        return carrier;
    }

    private OpArchive requireArchive(Long archiveId) {
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + archiveId);
        }
        return archive;
    }

    private static String normalizeType(String carrierType) {
        return ArchiveCarrier.ELECTRONIC.equalsIgnoreCase(carrierType)
                ? ArchiveCarrier.ELECTRONIC : ArchiveCarrier.PAPER;
    }

    private static Long userId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String boxRemark(String reason) {
        return blank(reason) ? "未填写原因" : reason.trim();
    }

    private static String appendRemark(String origin, String reason) {
        String tail = blank(reason) ? "已撤销" : "撤销原因：" + reason.trim();
        return blank(origin) ? tail : origin + "；" + tail;
    }
}
