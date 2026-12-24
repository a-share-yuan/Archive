USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_notice (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    notice_type VARCHAR(32) NOT NULL COMMENT 'BORROW_DUE_SOON临期/BORROW_OVERDUE逾期',
    biz_id BIGINT NOT NULL COMMENT '业务单据ID（借阅交接单）',
    archive_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    route VARCHAR(500) NOT NULL,
    dedup_key VARCHAR(160) NOT NULL,
    read_at DATETIME NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_notice_dedup (tenant_id, user_id, dedup_key),
    KEY idx_archive_notice_user (tenant_id, user_id, read_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案站内信与借阅提醒';
