USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_archive_appraisal (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    appraisal_no VARCHAR(64) NOT NULL,
    archive_id BIGINT NOT NULL,
    decision VARCHAR(16) NOT NULL COMMENT 'DESTROY销毁/RETAIN续存',
    opinion VARCHAR(1000) NOT NULL,
    extend_years INT NULL,
    old_destroy_date DATE NOT NULL,
    new_destroy_date DATE NOT NULL,
    operator_id BIGINT NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_appraisal_no (tenant_id, appraisal_no),
    KEY idx_archive_appraisal_archive (tenant_id, archive_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案到期价值研判与续存台账';
