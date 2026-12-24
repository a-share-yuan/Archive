-- =============================================================================
-- V1.4.0 历史卷回填（可重复执行 / 幂等）
--
-- 两件事：
--   A) voucher_id 回填 —— 让历史卷也能走「凭证穿透」入口。
--   B) paper_location 纸质位置补录 —— 从 卷→盒→货架 链路拼六段位置。
--
-- 设计原则：
--   1) 只补 NULL，不覆盖已有值（重复执行无副作用）；
--   2) 跨库部分（fssc.op_voucher）用条件注释包裹，会计库不可用时整段跳过不报错；
--   3) 每条 UPDATE 带明确 WHERE，禁止全表无条件写。
-- =============================================================================

USE fssc_archive;

-- -----------------------------------------------------------------------------
-- A1) voucher_id 回填：会计主库可访问时，按 单据ID + 凭证号 双条件唯一命中。
--     这是生产环境的权威回填口径（凭证 ID 是会计系统主键，档案库不自建号段）。
--     演示环境 fssc 库不存在，本段是注释，不会被 MySQL 执行。
--
-- UPDATE fssc_archive.op_archive a
-- JOIN fssc.op_voucher v
--   ON v.bill_id = a.bill_id AND v.voucher_no = a.ref_no
-- SET a.voucher_id = v.id, a.update_time = NOW()
-- WHERE a.voucher_id IS NULL
--   AND a.bill_id IS NOT NULL
--   AND a.ref_no IS NOT NULL AND a.ref_no <> ''
--   AND a.del_flag = 0;
-- -----------------------------------------------------------------------------

-- -----------------------------------------------------------------------------
-- A2) voucher_id 回填：卷内件凭证号反查（档案库内可独立完成）。
--     安全口径：只有当该卷存在卷内件 voucher_no，且 voucher_no 是纯数字，
--     且恰好等于本卷 ref_no 时，才据该数字回填 voucher_id。
--     ★ 不能只凭 ref_no 是数字就回填 —— ref_no 语义是"关联单号"，把单号当凭证 ID
--       会让凭证穿透查到错误凭证（比查不到更糟）。
-- -----------------------------------------------------------------------------
UPDATE op_archive a
SET a.voucher_id = CAST(a.ref_no AS UNSIGNED),
    a.update_time = NOW()
WHERE a.voucher_id IS NULL
  AND a.del_flag = 0
  AND a.ref_no REGEXP '^[0-9]+$'
  AND CAST(a.ref_no AS UNSIGNED) > 0
  AND EXISTS (
    SELECT 1 FROM op_archive_item it
    WHERE it.archive_id = a.id
      AND it.del_flag = 0
      AND it.voucher_no REGEXP '^[0-9]+$'
      AND CAST(it.voucher_no AS UNSIGNED) = CAST(a.ref_no AS UNSIGNED)
  );

-- -----------------------------------------------------------------------------
-- B) paper_location 纸质位置补录：卷 → 盒 → 货架 六段链路。
--    仅补 paper_location 为空、且已绑定 box_id 的纸质卷。
--    六段顺序：库房 / 货架 / 排 / 列 / 层 / 盒号 —— 与 ShelfService 口径一致。
-- -----------------------------------------------------------------------------
UPDATE op_archive a
JOIN ar_archive_box bx ON bx.id = a.box_id AND bx.del_flag = 0
JOIN ar_shelf sh ON sh.id = bx.shelf_id AND sh.del_flag = 0
SET a.paper_location = CONCAT(
        '库房 ', IFNULL(sh.area_name, '待登记'),
        ' / 货架 ', COALESCE(bx.shelf_code, sh.shelf_code, '待登记'),
        ' / 第 ', IFNULL(sh.row_no, '—'), ' 排',
        ' / 第 ', IFNULL(sh.col_no, '—'), ' 列',
        ' / 第 ', IFNULL(sh.layer_no, '—'), ' 层',
        ' / 盒 ', bx.box_no),
    a.update_time = NOW()
WHERE (a.paper_location IS NULL OR a.paper_location = '')
  AND a.del_flag = 0
  AND a.carrier_type = 'PAPER'
  AND a.box_id IS NOT NULL;

-- -----------------------------------------------------------------------------
-- C) 回填结果核对（执行后人工看一眼，不写数据）
-- -----------------------------------------------------------------------------
SELECT
  COUNT(*) AS total,
  SUM(voucher_id IS NOT NULL) AS with_voucher_id,
  SUM(box_id IS NOT NULL) AS with_box,
  SUM(paper_location IS NOT NULL AND paper_location <> '') AS with_location,
  SUM(carrier_type = 'ELECTRONIC') AS electronic
FROM op_archive
WHERE del_flag = 0;
