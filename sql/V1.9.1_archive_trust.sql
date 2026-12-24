USE fssc_archive;

DELIMITER $$
CREATE PROCEDURE archive_add_trust_columns()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_status'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_status VARCHAR(16) NOT NULL DEFAULT 'NOT_CONFIGURED'
            COMMENT 'RFC3161时间戳状态' AFTER integrity_status;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_serial_number'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_serial_number VARCHAR(128) DEFAULT NULL
            COMMENT '时间戳序列号' AFTER tsa_status;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_issued_at'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_issued_at DATETIME DEFAULT NULL
            COMMENT '时间戳签发时间' AFTER tsa_serial_number;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_token'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_token MEDIUMBLOB DEFAULT NULL
            COMMENT 'RFC3161时间戳令牌' AFTER tsa_issued_at;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_message'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_message VARCHAR(500) DEFAULT NULL
            COMMENT '时间戳获取或验证说明' AFTER tsa_token;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'signature_status'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN signature_status VARCHAR(16) NOT NULL DEFAULT 'WARN'
            COMMENT 'PDF/OFD电子签名状态' AFTER tsa_message;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'signature_message'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN signature_message VARCHAR(1000) DEFAULT NULL
            COMMENT '电子签名验签说明' AFTER signature_status;
    END IF;
END$$
DELIMITER ;

CALL archive_add_trust_columns();
DROP PROCEDURE IF EXISTS archive_add_trust_columns;
