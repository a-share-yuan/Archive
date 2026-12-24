-- =============================================================================
-- 检索索引增强（DM8 一次性脚本）
-- 卷级目录要素 + 卷级元数据著录值入库，件文本补件级档号；补 destroy_date 索引。
-- 首次升级执行一次；重复执行会先清空三类索引行再重建，结果一致。
-- =============================================================================

CREATE INDEX idx_t_tenant_destroy_date ON op_archive (tenant_id, destroy_date);

DELETE FROM ar_archive_search WHERE source_type IN ('ARCHIVE', 'METADATA', 'ITEM');

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, id, 'ARCHIVE', id,
       TRIM(COALESCE(archive_no, '') || ' ' || COALESCE(archive_code, '') || ' ' ||
            COALESCE(ref_no, '') || ' ' || COALESCE(title, '') || ' ' ||
            COALESCE(related_ids, '')),
       CURRENT_TIMESTAMP
FROM op_archive
WHERE del_flag = 0;

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'METADATA', archive_id,
       LISTAGG(CAST(NULLIF(TRIM(field_value), '') AS VARCHAR(1000)), ' ')
           WITHIN GROUP (ORDER BY sort_no),
       CURRENT_TIMESTAMP
FROM ar_archive_metadata
WHERE del_flag = 0
GROUP BY tenant_id, archive_id
HAVING MAX(NULLIF(TRIM(field_value), '')) IS NOT NULL;

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ITEM', id,
       TRIM(COALESCE(title, '') || ' ' || COALESCE(voucher_no, '') || ' ' ||
            COALESCE(bill_no, '') || ' ' || COALESCE(archive_no, '') || ' ' ||
            COALESCE(remark, '')),
       CURRENT_TIMESTAMP
FROM op_archive_item
WHERE del_flag = 0;
