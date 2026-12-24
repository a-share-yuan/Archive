package com.fssc.archive.shelf.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.org.OrgGuard;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

import lombok.RequiredArgsConstructor;

/**
 * 库位与档案盒服务。
 *
 * <p>提供凭证 → 档案卷 → 档案盒 → 库位货架号的取件定位。</p>
 */
@Service
@RequiredArgsConstructor
public class ShelfService {

    private final ArShelfMapper shelfMapper;
    private final ArArchiveBoxMapper boxMapper;
    private final OpArchiveMapper archiveMapper;
    private final OrgGuard orgGuard;

    /**
     * 新增库位。
     *
     * @param shelf 库位
     * @return 新库位 ID
     */
    @Transactional
    public Long createShelf(ArShelf shelf) {
        shelf.setTenantId(TenantContext.getTenantId());
        if (shelf.getShelfCode() == null || shelf.getShelfCode().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "货架号不能为空，请使用规则生成");
        }
        shelf.setShelfCode(shelf.getShelfCode().trim());
        if (shelf.getStatus() == null) {
            shelf.setStatus("NORMAL");
        }
        if (shelf.getUsedCount() == null) {
            shelf.setUsedCount(0);
        }
        // 货架号租户内唯一
        Long dup = shelfMapper.selectCount(new LambdaQueryWrapper<ArShelf>()
                .eq(ArShelf::getShelfCode, shelf.getShelfCode()));
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "货架号已存在：" + shelf.getShelfCode());
        }
        shelfMapper.insert(shelf);
        return shelf.getId();
    }

    /**
     * 新增档案盒。
     *
     * @param box 档案盒
     * @return 新盒 ID
     */
    @Transactional
    public Long createBox(ArArchiveBox box) {
        box.setTenantId(TenantContext.getTenantId());
        if (box.getBoxNo() == null || box.getBoxNo().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盒号不能为空，请使用规则生成");
        }
        box.setBoxNo(box.getBoxNo().trim());
        if (box.getStatus() == null) {
            box.setStatus("OPEN");
        }
        if (box.getVolumeCount() == null) {
            box.setVolumeCount(0);
        }
        Long dup = boxMapper.selectCount(new LambdaQueryWrapper<ArArchiveBox>()
                .eq(ArArchiveBox::getBoxNo, box.getBoxNo()));
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盒号已存在：" + box.getBoxNo());
        }
        // 补冗余货架号（免联表直显）
        ArShelf shelf = null;
        if (box.getShelfId() != null) {
            shelf = shelfMapper.selectById(box.getShelfId());
            if (shelf == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "库位不存在：" + box.getShelfId());
            }
            if ("DISABLED".equals(shelf.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "库位已停用，不得放入档案盒：" + shelf.getShelfCode());
            }
            int used = shelf.getUsedCount() == null ? 0 : shelf.getUsedCount();
            if (shelf.getCapacity() != null && used >= shelf.getCapacity()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "库位已满：" + shelf.getShelfCode());
            }
            box.setShelfCode(shelf.getShelfCode());
        }
        boxMapper.insert(box);
        if (shelf != null) {
            shelf.setUsedCount((shelf.getUsedCount() == null ? 0 : shelf.getUsedCount()) + 1);
            shelfMapper.updateById(shelf);
        }
        return box.getId();
    }

    /**
     * 把档案卷装盒（写入 box_id，形成取件链路）。
     *
     * @param archiveId 档案卷 ID
     * @param boxId     档案盒 ID
     */
    @Transactional
    public void bindArchiveToBox(Long archiveId, Long boxId) {
        ArArchiveBox box = boxMapper.selectById(boxId);
        if (box == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案盒不存在：" + boxId);
        }
        box.setVolumeCount((box.getVolumeCount() == null ? 0 : box.getVolumeCount()) + 1);
        boxMapper.updateById(box);
    }

    /**
     * 库位列表。
     *
     * @param areaName 区域（可空）
     * @return 库位列表
     */
    public List<ArShelf> listShelves(String areaName) {
        LambdaQueryWrapper<ArShelf> qw = new LambdaQueryWrapper<>();
        if (areaName != null && !areaName.isBlank()) {
            qw.eq(ArShelf::getAreaName, areaName);
        }
        return shelfMapper.selectList(qw.orderByAsc(ArShelf::getShelfCode));
    }

    /**
     * 档案盒列表。
     *
     * @param archiveYear 年度（可空）
     * @return 档案盒列表
     */
    public List<ArArchiveBox> listBoxes(Integer archiveYear) {
        LambdaQueryWrapper<ArArchiveBox> qw = new LambdaQueryWrapper<>();
        if (archiveYear != null) {
            qw.eq(ArArchiveBox::getArchiveYear, archiveYear);
        }
        return boxMapper.selectList(qw.orderByDesc(ArArchiveBox::getId));
    }

    /**
     * 批量补齐档案的实物位置：卷 → 盒 → 库位。
     *
     * <p>盒优先按 {@code shelf_id} 找库位，缺失或未命中时按盒上的 {@code shelf_code} 回退；
     * 返回的货架号一律取 {@code ar_shelf.shelf_code}，{@code paper_location} 只表示原件保管地点，
     * 不能冒充库位货架号。盒、库位均按 ID 批量查询，不逐行打库。
     */
    public void fillArchiveLocations(List<OpArchive> archives) {
        if (archives == null || archives.isEmpty()) {
            return;
        }
        Set<Long> boxIds = new HashSet<>();
        for (OpArchive archive : archives) {
            if (archive != null && archive.getBoxId() != null) {
                boxIds.add(archive.getBoxId());
            }
        }
        Map<Long, ArArchiveBox> boxes = new HashMap<>();
        if (!boxIds.isEmpty()) {
            for (ArArchiveBox box : boxMapper.selectList(new LambdaQueryWrapper<ArArchiveBox>()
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
            if (box.getShelfCode() != null && !box.getShelfCode().isBlank()) {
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

        for (OpArchive archive : archives) {
            if (archive == null) {
                continue;
            }
            clearArchiveLocation(archive);
            ArArchiveBox box = boxes.get(archive.getBoxId());
            if (box == null) {
                continue;
            }
            archive.setBoxNo(box.getBoxNo());
            ArShelf shelf = box.getShelfId() == null ? null : shelvesById.get(box.getShelfId());
            if (shelf == null && box.getShelfCode() != null && !box.getShelfCode().isBlank()) {
                shelf = shelvesByCode.get(box.getShelfCode());
            }
            if (shelf != null) {
                archive.setShelfId(shelf.getId());
                archive.setShelfCode(shelf.getShelfCode());
                archive.setAreaName(shelf.getAreaName());
                archive.setRowNo(shelf.getRowNo());
                archive.setColNo(shelf.getColNo());
                archive.setLayerNo(shelf.getLayerNo());
            }
        }
    }

    /**
     * 单卷完整取件位置，供生命周期定位端点直接返回。
     * 所有键始终保留；无档案或无实体库位时值为空，货架号沿用旧端点的空字符串语义。
     */
    public Map<String, Object> locationOf(Long archiveId) {
        OpArchive archive = archiveId == null ? null : archiveMapper.selectById(archiveId);
        if (archive != null) {
            orgGuard.assertVisible(archive.getCompanyId(), archive.getFilingUserId());
            fillArchiveLocations(List.of(archive));
        }
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("shelfCode", archive == null || archive.getShelfCode() == null ? "" : archive.getShelfCode());
        location.put("boxId", archive == null ? null : archive.getBoxId());
        location.put("boxNo", archive == null ? null : archive.getBoxNo());
        location.put("shelfId", archive == null ? null : archive.getShelfId());
        location.put("areaName", archive == null ? null : archive.getAreaName());
        location.put("rowNo", archive == null ? null : archive.getRowNo());
        location.put("colNo", archive == null ? null : archive.getColNo());
        location.put("layerNo", archive == null ? null : archive.getLayerNo());
        location.put("paperLocation", archive == null ? null : archive.getPaperLocation());
        return location;
    }

    private void clearArchiveLocation(OpArchive archive) {
        archive.setShelfId(null);
        archive.setShelfCode(null);
        archive.setBoxNo(null);
        archive.setAreaName(null);
        archive.setRowNo(null);
        archive.setColNo(null);
        archive.setLayerNo(null);
    }

    /**
     * 按货架号查库位（取件定位）。
     *
     * @param shelfCode 货架号
     * @return 库位；查不到返回 null
     */
    public ArShelf findByCode(String shelfCode) {
        return ArchiveDatabaseDialect.selectFirst(shelfMapper, new LambdaQueryWrapper<ArShelf>()
                .eq(ArShelf::getShelfCode, shelfCode));
    }
}
