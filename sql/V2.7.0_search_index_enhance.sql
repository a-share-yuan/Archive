USE fssc_archive;

-- =============================================================================
-- 检索索引增强：卷级目录要素 + 卷级元数据著录值入库，件文本补件级档号；
-- 并为到期处置视图补 destroy_date 索引。
-- 幂等：索引存在即跳过；索引行按唯一键 upsert，可重复执行。
-- =============================================================================

SET SESSION group_concat_max_len = 60000;

DELIMITER $$
CREATE PROCEDURE archive_add_search_indexes()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'op_archive'
          AND INDEX_NAME = 'idx_t_tenant_destroy_date'
    ) THEN
        ALTER TABLE op_archive ADD KEY idx_t_tenant_destroy_date (tenant_id, destroy_date);
    END IF;
END$$
DELIMITER ;

CALL archive_add_search_indexes();
DROP PROCEDURE IF EXISTS archive_add_search_indexes;

-- 卷级目录要素：档案号／编码／关联单号／题名／关联ID
INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, id, 'ARCHIVE', id,
       CONCAT_WS(' ', NULLIF(TRIM(archive_no), ''), NULLIF(TRIM(archive_code), ''),
                 NULLIF(TRIM(ref_no), ''), NULLIF(TRIM(title), ''),
                 NULLIF(TRIM(related_ids), '')), NOW()
FROM op_archive
WHERE del_flag = 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text), created_at = VALUES(created_at);

-- 卷级元数据著录值：一卷一行，值为该卷全部著录字段文本
INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'METADATA', archive_id,
       GROUP_CONCAT(NULLIF(TRIM(field_value), '') ORDER BY sort_no SEPARATOR ' '), NOW()
FROM ar_archive_metadata
WHERE del_flag = 0
GROUP BY tenant_id, archive_id
HAVING SUM(CASE WHEN field_value IS NOT NULL AND TRIM(field_value) <> '' THEN 1 ELSE 0 END) > 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text), created_at = VALUES(created_at);

-- 件行重建：补入件级档号 archive_no（V1.9.3 新增列），其余口径与首次索引一致
INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ITEM', id,
       CONCAT_WS(' ', NULLIF(TRIM(title), ''), NULLIF(TRIM(voucher_no), ''),
                 NULLIF(TRIM(bill_no), ''), NULLIF(TRIM(archive_no), ''),
                 NULLIF(TRIM(remark), '')), NOW()
FROM op_archive_item
WHERE del_flag = 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text), created_at = VALUES(created_at);
