-- =============================================================================
-- V2.9.3  大数据量查询性能优化（100 万卷压测实证）
--
-- 背景（2026-12-16 100 万数据压测）：
--   列表首页默认按创建时间倒序，现有索引 idx_t_del_comp_ct 把 company_id 放在
--   create_time 之前，而列表查询未带 company_id，导致 create_time 用不上，
--   触发全表 filesort（扫描约 47.8 万行），单次约 10 秒；慢查询占满 HikariCP
--   20 个连接后，高并发下大量请求报 Failed to obtain JDBC Connection。
--
-- 本次改动（纯索引 DDL，不改表数据、不改业务代码）：
--   ① idx_t_del_ct(tenant_id, del_flag, create_time)
--      覆盖列表默认排序 WHERE tenant_id=? AND del_flag=0 ORDER BY create_time DESC，
--      消除 filesort；同时被深分页、档号筛选共用。
--   ② idx_stats_status_year(tenant_id, archive_status, archive_year)
--      覆盖统计看板 GROUP BY archive_status + 年度过滤，改全表聚合为索引聚合。
--
-- 前置：V1.0.0_archive_baseline.sql（op_archive）
-- 幂等策略：先查 information_schema.STATISTICS，索引不存在才 ADD，可重复执行。
-- 在线 DDL：MySQL 8 InnoDB ADD INDEX 默认 ALGORITHM=INPLACE, LOCK=NONE，不锁写入。
-- 回滚：DROP INDEX idx_t_del_ct ON op_archive; DROP INDEX idx_stats_status_year ON op_archive;
-- =============================================================================

USE `fssc_archive`;

-- ① 列表默认排序索引
SET @idx1 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive'
    AND INDEX_NAME = 'idx_t_del_ct'
);
SET @sql1 = IF(@idx1 = 0,
  'ALTER TABLE `op_archive` ADD INDEX `idx_t_del_ct` (`tenant_id`, `del_flag`, `create_time`)',
  'SELECT ''idx_t_del_ct already exists'' AS msg'
);
PREPARE stmt1 FROM @sql1; EXECUTE stmt1; DEALLOCATE PREPARE stmt1;

-- ② 统计看板聚合索引
SET @idx2 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive'
    AND INDEX_NAME = 'idx_stats_status_year'
);
SET @sql2 = IF(@idx2 = 0,
  'ALTER TABLE `op_archive` ADD INDEX `idx_stats_status_year` (`tenant_id`, `archive_status`, `archive_year`)',
  'SELECT ''idx_stats_status_year already exists'' AS msg'
);
PREPARE stmt2 FROM @sql2; EXECUTE stmt2; DEALLOCATE PREPARE stmt2;

-- ③ 全局搜索 ar_archive_search 按创建时间倒序取 TopN。
--    注：LIKE 前导通配符本身用不上全文索引（本批造数词元高度重复，MATCH 反触发
--    FTS cache 溢出错误 188），故不加 FULLTEXT，改加 (tenant_id, created_at)
--    让 ORDER BY + LIMIT 走索引倒序、命中即停，避免全表 filesort。
SET @idx3 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_search'
    AND INDEX_NAME = 'idx_tenant_created'
);
SET @sql3 = IF(@idx3 = 0,
  'ALTER TABLE `ar_archive_search` ADD INDEX `idx_tenant_created` (`tenant_id`, `created_at`)',
  'SELECT ''idx_tenant_created already exists'' AS msg'
);
PREPARE stmt3 FROM @sql3; EXECUTE stmt3; DEALLOCATE PREPARE stmt3;

-- ④ 全局搜索全文臂：search_text 前缀索引。
--    配合 GlobalSearchService 的「前缀匹配优先」改造：用户输档号/单号前缀时走 range 索引，
--    实测该臂 2640ms → 20ms。前缀索引只索引每个词前 32 字符，性价比高。
SET @idx4 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_search'
    AND INDEX_NAME = 'idx_search_text_prefix'
);
SET @sql4 = IF(@idx4 = 0,
  'ALTER TABLE `ar_archive_search` ADD INDEX `idx_search_text_prefix` (`search_text`(32))',
  'SELECT ''idx_search_text_prefix already exists'' AS msg'
);
PREPARE stmt4 FROM @sql4; EXECUTE stmt4; DEALLOCATE PREPARE stmt4;

-- 验证
SELECT TABLE_NAME, INDEX_NAME, COLUMN_NAME, SEQ_IN_INDEX
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'op_archive' AND INDEX_NAME IN ('idx_t_del_ct', 'idx_stats_status_year'))
    OR (TABLE_NAME = 'ar_archive_search' AND INDEX_NAME IN ('idx_tenant_created', 'idx_search_text_prefix')))
ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;
