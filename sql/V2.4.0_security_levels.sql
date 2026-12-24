-- =============================================================================
-- 第二轮功能完善 · R05 密级管理
-- 说明：新增档案密级、用户密级与密级变更记录；脚本可重复执行（MySQL 8）。
-- =============================================================================

USE `fssc_archive`;

-- 档案密级：PUBLIC/INTERNAL/CONFIDENTIAL/SECRET，历史数据按 INTERNAL 处理
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `op_archive` ADD COLUMN `security_level` varchar(16) NOT NULL DEFAULT ''INTERNAL'' COMMENT ''密级 PUBLIC/INTERNAL/CONFIDENTIAL/SECRET'' AFTER `archive_status`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'security_level');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 用户密级：决定可读的最高密级，默认 INTERNAL
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_user` ADD COLUMN `security_level` varchar(16) NOT NULL DEFAULT ''INTERNAL'' COMMENT ''用户密级'' AFTER `status`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'security_level');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `ar_security_level_change` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_id` bigint NOT NULL,
  `from_level` varchar(16) DEFAULT NULL,
  `to_level` varchar(16) NOT NULL,
  `reason` varchar(500) NOT NULL,
  `operator_id` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_time` (`tenant_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案密级变更记录';

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:security','密级管理','API',46,1,'调整档案密级与用户密级'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:security');

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'sys:user:update','用户编辑','API',23,1,'维护用户资料与密级'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:user:update');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:security'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:security');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'SECURITY_OFFICER','compliance:archive:security'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='SECURITY_OFFICER' AND `perm_code`='compliance:archive:security');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','sys:user:update'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='sys:user:update');
