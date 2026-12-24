USE `fssc_archive`;

SET @audit_hash_algorithm_exists = (
  SELECT COUNT(*)
  FROM `information_schema`.`COLUMNS`
  WHERE `TABLE_SCHEMA` = DATABASE()
    AND `TABLE_NAME` = 'ar_audit_log_chain'
    AND `COLUMN_NAME` = 'hash_algorithm'
);
SET @audit_hash_algorithm_sql = IF(@audit_hash_algorithm_exists = 0,
  'ALTER TABLE `ar_audit_log_chain` ADD COLUMN `hash_algorithm` VARCHAR(16) NOT NULL DEFAULT ''SHA256'' COMMENT ''SHA256/SM3'' AFTER `event_type`',
  'SELECT 1');
PREPARE audit_hash_algorithm_stmt FROM @audit_hash_algorithm_sql;
EXECUTE audit_hash_algorithm_stmt;
DEALLOCATE PREPARE audit_hash_algorithm_stmt;
