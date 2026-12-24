-- =============================================================================
-- 检索索引增强（KingbaseES 一次性脚本）
-- 卷级目录要素 + 卷级元数据著录值入库，件文本补件级档号；补 destroy_date 索引。
-- 首次升级执行一次；索引与索引行均幂等，可重复执行。
-- =============================================================================

CREATE INDEX IF NOT EXISTS idx_t_tenant_destroy_date ON op_archive (tenant_id, destroy_date);

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, id, 'ARCHIVE', id,
       trim(concat_ws(' ', NULLIF(trim(archive_no), ''), NULLIF(trim(archive_code), ''),
                      NULLIF(trim(ref_no), ''), NULLIF(trim(title), ''),
                      NULLIF(trim(related_ids), ''))),
       CURRENT_TIMESTAMP
FROM op_archive
WHERE del_flag = 0
ON CONFLICT (tenant_id, source_type, source_id, archive_id)
DO UPDATE SET search_text = EXCLUDED.search_text, created_at = EXCLUDED.created_at;

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'METADATA', archive_id,
       string_agg(NULLIF(trim(field_value), ''), ' ' ORDER BY sort_no),
       CURRENT_TIMESTAMP
FROM ar_archive_metadata
WHERE del_flag = 0
GROUP BY tenant_id, archive_id
HAVING max(NULLIF(trim(field_value), '')) IS NOT NULL
ON CONFLICT (tenant_id, source_type, source_id, archive_id)
DO UPDATE SET search_text = EXCLUDED.search_text, created_at = EXCLUDED.created_at;

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ITEM', id,
       trim(concat_ws(' ', NULLIF(trim(title), ''), NULLIF(trim(voucher_no), ''),
                      NULLIF(trim(bill_no), ''), NULLIF(trim(archive_no), ''),
                      NULLIF(trim(remark), ''))),
       CURRENT_TIMESTAMP
FROM op_archive_item
WHERE del_flag = 0
ON CONFLICT (tenant_id, source_type, source_id, archive_id)
DO UPDATE SET search_text = EXCLUDED.search_text, created_at = EXCLUDED.created_at;
