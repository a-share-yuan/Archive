USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_archive_search (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    archive_id BIGINT NOT NULL,
    source_type VARCHAR(16) NOT NULL,
    source_id BIGINT NOT NULL,
    search_text TEXT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_search_source (tenant_id, source_type, source_id, archive_id),
    KEY idx_archive_search_archive (tenant_id, archive_id),
    FULLTEXT KEY ft_archive_search_text (search_text) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ITEM', id,
       CONCAT_WS(' ', NULLIF(TRIM(title), ''), NULLIF(TRIM(voucher_no), ''),
                 NULLIF(TRIM(bill_no), ''), NULLIF(TRIM(remark), '')), NOW()
FROM op_archive_item
WHERE del_flag = 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text);

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ATTACHMENT', id,
       NULLIF(TRIM(file_name), ''), NOW()
FROM archive_attachment
WHERE file_name IS NOT NULL AND TRIM(file_name) <> ''
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text);
