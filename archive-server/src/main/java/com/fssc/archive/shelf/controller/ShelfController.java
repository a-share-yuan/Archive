package com.fssc.archive.shelf.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.framework.log.OperLog;
import com.fssc.archive.framework.security.annotation.RequiresPerm;
import com.fssc.archive.lifecycle.entity.ArBoxOperation;
import com.fssc.archive.lifecycle.service.ArchiveBoxingService;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.service.LayoutCodeService;
import com.fssc.archive.shelf.service.ShelfLabelService;
import com.fssc.archive.shelf.service.ShelfService;

import lombok.RequiredArgsConstructor;

/**
 * 库位 / 档案盒控制器。
 *
 * <p>权限码沿用档案库体系：{@code compliance:archive:list} 看、{@code compliance:archive:create} 建。
 */
@RestController
@RequestMapping("/api/tenant/archive/shelf")
@RequiredArgsConstructor
public class ShelfController {

    private final ShelfService shelfService;
    private final LayoutCodeService layoutCodeService;
    private final ShelfLabelService shelfLabelService;
    private final ArchiveBoxingService boxingService;

    /** 库位列表 */
    @GetMapping("/list")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArShelf>> listShelves(@RequestParam(required = false) String areaName) {
        return Result.success(shelfService.listShelves(areaName));
    }

    /** 档案盒列表 */
    @GetMapping("/boxes")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArArchiveBox>> listBoxes(@RequestParam(required = false) Integer archiveYear) {
        return Result.success(shelfService.listBoxes(archiveYear));
    }

    /** 按已定位档案的货架号补充库位详情；不用于按货架号查询档案。 */
    @GetMapping("/by-code/{shelfCode}")
    @RequiresPerm("compliance:archive:list")
    public Result<ArShelf> findByCode(@PathVariable String shelfCode) {
        return Result.success(shelfService.findByCode(shelfCode));
    }

    /** 按规则生成货架号 */
    @GetMapping("/code/shelf")
    @RequiresPerm("compliance:archive:create")
    public Result<String> suggestShelfCode(@RequestParam(required = false) String areaCode,
                                           @RequestParam(required = false) Integer rowNo,
                                           @RequestParam(required = false) Integer colNo,
                                           @RequestParam(required = false) Integer layerNo) {
        return Result.success(layoutCodeService.suggestShelfCode(areaCode, rowNo, colNo, layerNo));
    }

    /** 按规则生成下一个盒号 */
    @GetMapping("/code/box")
    @RequiresPerm("compliance:archive:create")
    public Result<String> suggestBoxCode(@RequestParam(required = false) Integer archiveYear) {
        return Result.success(layoutCodeService.suggestBoxCode(archiveYear));
    }

    /** 盒脊标签（Code128 盒号 + 二维码定位） */
    @GetMapping("/box/{boxId}/label")
    @RequiresPerm("compliance:archive:list")
    public Result<ShelfLabelService.BoxLabel> boxLabel(@PathVariable Long boxId) {
        return Result.success(shelfLabelService.createBoxLabel(boxId));
    }

    /** 新增库位 */
    @PostMapping
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "新增库位")
    public Result<Long> createShelf(@RequestBody ArShelf shelf) {
        return Result.success(shelfService.createShelf(shelf));
    }

    /** 新增档案盒 */
    @PostMapping("/box")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "CREATE", desc = "新增档案盒")
    public Result<Long> createBox(@RequestBody ArArchiveBox box) {
        return Result.success(shelfService.createBox(box));
    }

    /** 盒内卷清单。 */
    @GetMapping("/box/{boxId}/volumes")
    @RequiresPerm("compliance:archive:list")
    public Result<List<OpArchive>> boxVolumes(@PathVariable Long boxId) {
        return Result.success(boxingService.listBoxVolumes(boxId));
    }

    /** 盒级操作台账（封/拆/移库）。 */
    @GetMapping("/box/{boxId}/operations")
    @RequiresPerm("compliance:archive:list")
    public Result<List<ArBoxOperation>> boxOperations(@PathVariable Long boxId) {
        return Result.success(boxingService.boxOperations(boxId));
    }

    /** 封盒（盒列表独立入口）。 */
    @PostMapping("/box/{boxId}/seal")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "档案盒封盒")
    public Result<Void> sealBox(@PathVariable Long boxId) {
        boxingService.sealBox(boxId);
        return Result.success();
    }

    /** 拆封：必须填写原因，仅管理员/安全保密员。 */
    @PostMapping("/box/{boxId}/unseal")
    @RequiresPerm("compliance:archive:unseal")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "档案盒拆封")
    public Result<Void> unsealBox(@PathVariable Long boxId, @RequestBody Map<String, Object> body) {
        boxingService.unsealBox(boxId,
                body.get("reason") == null ? null : String.valueOf(body.get("reason")));
        return Result.success();
    }

    /** 整盒移库。 */
    @PostMapping("/box/{boxId}/move")
    @RequiresPerm("compliance:archive:create")
    @OperLog(module = "ARCHIVE", operType = "UPDATE", desc = "档案盒整盒移库")
    public Result<Void> moveBox(@PathVariable Long boxId, @RequestBody Map<String, Object> body) {
        Long shelfId = body.get("shelfId") == null ? null : Long.valueOf(body.get("shelfId").toString());
        boxingService.moveBox(boxId, shelfId,
                body.get("reason") == null ? null : String.valueOf(body.get("reason")));
        return Result.success();
    }
}
