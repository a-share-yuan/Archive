USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_metadata_template (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    template_code VARCHAR(64) NOT NULL,
    template_name VARCHAR(120) NOT NULL,
    biz_type VARCHAR(64) NULL,
    fields_json LONGTEXT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_metadata_template_code (tenant_id, template_code),
    KEY idx_metadata_template_biz (tenant_id, biz_type, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案元数据模板';

CREATE TABLE IF NOT EXISTS ar_archive_metadata (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    archive_id BIGINT NOT NULL,
    template_id BIGINT NULL,
    field_code VARCHAR(64) NOT NULL,
    field_name VARCHAR(120) NOT NULL,
    field_type VARCHAR(16) NOT NULL DEFAULT 'text',
    required TINYINT NOT NULL DEFAULT 0,
    field_value VARCHAR(1000) NULL,
    sort_no INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_metadata_field (tenant_id, archive_id, field_code),
    KEY idx_archive_metadata_archive (tenant_id, archive_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案卷元数据值';

CREATE TABLE IF NOT EXISTS ar_archive_no_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    rule_code VARCHAR(64) NOT NULL,
    rule_name VARCHAR(120) NOT NULL,
    biz_type VARCHAR(64) NULL,
    template VARCHAR(300) NOT NULL,
    fond_no VARCHAR(32) NOT NULL DEFAULT '00',
    catalog_no VARCHAR(32) NOT NULL DEFAULT '01',
    enabled TINYINT NOT NULL DEFAULT 1,
    priority INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_no_rule_code (tenant_id, rule_code),
    KEY idx_archive_no_rule_match (tenant_id, enabled, priority)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档号生成规则';

DELIMITER $$
CREATE PROCEDURE archive_add_metadata_archive_no_columns()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_metadata' AND COLUMN_NAME = 'field_type'
    ) THEN
        ALTER TABLE ar_archive_metadata ADD COLUMN field_type VARCHAR(16) NOT NULL DEFAULT 'text'
            COMMENT '字段类型：text/number/date' AFTER field_name;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_metadata' AND COLUMN_NAME = 'required'
    ) THEN
        ALTER TABLE ar_archive_metadata ADD COLUMN required TINYINT NOT NULL DEFAULT 0
            COMMENT '是否必填' AFTER field_type;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive_item' AND COLUMN_NAME = 'archive_no'
    ) THEN
        ALTER TABLE op_archive_item ADD COLUMN archive_no VARCHAR(128) DEFAULT NULL
            COMMENT '件级档号' AFTER seq_no;
    END IF;
END$$
DELIMITER ;

CALL archive_add_metadata_archive_no_columns();
DROP PROCEDURE IF EXISTS archive_add_metadata_archive_no_columns;

UPDATE ar_metadata_template
SET tenant_id = 1
WHERE tenant_id = 999999
  AND template_code IN ('VOUCHER_BASIC', 'LEDGER_BASIC');

UPDATE ar_archive_no_rule
SET tenant_id = 1
WHERE tenant_id = 999999
  AND rule_code = 'DEFAULT';

INSERT IGNORE INTO ar_metadata_template
    (tenant_id, template_code, template_name, biz_type, fields_json, enabled)
VALUES
    (1, 'VOUCHER_BASIC', '会计凭证基础元数据', 'VOUCHER', '[{"code":"voucherNo","label":"凭证号","type":"text","required":true},{"code":"voucherDate","label":"凭证日期","type":"date","required":false},{"code":"amount","label":"金额","type":"number","required":false},{"code":"counterparty","label":"对方单位","type":"text","required":false},{"code":"invoiceNo","label":"发票号","type":"text","required":false}]', 1),
    (1, 'LEDGER_BASIC', '会计账簿基础元数据', 'LEDGER', '[{"code":"accountYear","label":"会计年度","type":"text","required":true},{"code":"accountPeriod","label":"会计期间","type":"text","required":false},{"code":"bookName","label":"账簿名称","type":"text","required":false}]', 1);

INSERT IGNORE INTO ar_archive_no_rule
    (tenant_id, rule_code, rule_name, biz_type, template, fond_no, catalog_no, enabled, priority)
VALUES
    (1, 'DEFAULT', '默认档号规则', NULL, '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}', '00', '01', 1, 0);

UPDATE ar_archive_no_rule
SET template = '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}'
WHERE tenant_id = 1 AND rule_code = 'DEFAULT'
  AND template = '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}';
