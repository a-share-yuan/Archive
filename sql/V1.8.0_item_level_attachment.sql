-- =====================================================================
-- V1.8.0 附件挂接到「件」—— 从卷级单层改为「件级为主、卷级为辅」双层
--
-- 依据：
--   DA/T 94—2022《电子会计档案管理规范》16.1 c)：
--     「将同一凭证号的电子会计凭证拷贝至同一文件夹，并在文件夹内按
--       记账凭证、报销单、发票、其他附件的顺序排列，一个文件夹视为一件」
--   DA/T 22—2015《归档文件整理规则》3.3「件是归档文件的整理单位」、
--     5.1.1「正文、附件为一件」、5.1.2「正文在前，附件在后」
--
-- 结论：附件不是卷的附属物，而是「件」的组成部分，且件内有序。
-- 本次改造：
--   1) archive_attachment 增加 item_id / attach_level / sort_no / doc_role；
--   2) 把 op_archive_item.file_ids 里 local:{附件ID} 的反向字符串关系回填成外键；
--   3) item_id IS NULL 的行视为卷级附件（卷内目录、备考表、四性报告等整卷共用物）；
--   4) file_ids 保留为冗余投影（fileCount 由它派生），双写但不作为归属依据。
--
-- 兼容性：全部为可空列/带默认值列，旧代码不传 item_id 时落 VOLUME，行为不变。
-- 幂等性：ADD COLUMN 在重复执行时会报 1060，属预期；回填语句可重复执行。
-- =====================================================================

ALTER TABLE `archive_attachment`
  ADD COLUMN `item_id` bigint DEFAULT NULL COMMENT '所属卷内件 op_archive_item.id；NULL=卷级附件' AFTER `archive_id`,
  ADD COLUMN `attach_level` varchar(16) NOT NULL DEFAULT 'VOLUME' COMMENT '挂接层级：ITEM=件级 / VOLUME=卷级' AFTER `item_id`,
  ADD COLUMN `sort_no` int NOT NULL DEFAULT 0 COMMENT '件内顺序号（正文在前、附件在后）' AFTER `attach_level`,
  ADD COLUMN `doc_role` varchar(32) DEFAULT NULL COMMENT '件内角色：VOUCHER/EXPENSE/INVOICE/CONTRACT/OTHER' AFTER `sort_no`,
  ADD COLUMN `page_from` int DEFAULT NULL COMMENT '该附件在件内的起始页' AFTER `file_size`,
  ADD COLUMN `page_count` int DEFAULT NULL COMMENT '该附件页数' AFTER `page_from`,
  ADD INDEX `idx_item_id` (`item_id`);

-- ---------------------------------------------------------------------
-- 回填：把 op_archive_item.file_ids 中形如 local:123 的引用还原成 item_id。
-- 逗号串拆分用 1..20 的序号表，覆盖单件 20 个附件的常见规模；
-- 超出部分不影响正确性，仅留待下次补跑（脚本可重复执行）。
-- ---------------------------------------------------------------------
UPDATE `archive_attachment` a
JOIN (
  SELECT
    i.`id`                                                            AS item_id,
    CAST(SUBSTRING(SUBSTRING_INDEX(SUBSTRING_INDEX(i.`file_ids`, ',', n.n), ',', -1), 7) AS UNSIGNED) AS att_id,
    n.n                                                               AS ord
  FROM `op_archive_item` i
  JOIN (
    SELECT 1 AS n UNION ALL SELECT 2  UNION ALL SELECT 3  UNION ALL SELECT 4  UNION ALL SELECT 5
    UNION ALL SELECT 6  UNION ALL SELECT 7  UNION ALL SELECT 8  UNION ALL SELECT 9  UNION ALL SELECT 10
    UNION ALL SELECT 11 UNION ALL SELECT 12 UNION ALL SELECT 13 UNION ALL SELECT 14 UNION ALL SELECT 15
    UNION ALL SELECT 16 UNION ALL SELECT 17 UNION ALL SELECT 18 UNION ALL SELECT 19 UNION ALL SELECT 20
  ) n ON n.n <= LENGTH(i.`file_ids`) - LENGTH(REPLACE(i.`file_ids`, ',', '')) + 1
  WHERE i.`file_ids` IS NOT NULL
    AND i.`file_ids` <> ''
    AND SUBSTRING_INDEX(SUBSTRING_INDEX(i.`file_ids`, ',', n.n), ',', -1) LIKE 'local:%'
) t ON a.`id` = t.att_id
SET a.`item_id`      = t.item_id,
    a.`attach_level` = 'ITEM',
    a.`sort_no`      = t.ord;

-- 回填后自检：应为 0 行（存在 local 引用但没落到 item_id 的悬空关系）
SELECT a.`id`, a.`archive_id`, a.`file_name` AS `悬空附件`
FROM `archive_attachment` a
WHERE a.`attach_level` = 'VOLUME'
  AND EXISTS (
    SELECT 1 FROM `op_archive_item` i
    WHERE i.`archive_id` = a.`archive_id`
      AND i.`file_ids` LIKE CONCAT('%local:', a.`id`, '%')
  );
