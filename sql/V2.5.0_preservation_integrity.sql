-- =============================================================================
-- 第二轮功能完善 · R06 长期保存与完整性巡检
-- =============================================================================

USE `fssc_archive`;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `op_archive` ADD COLUMN `preservation_status` varchar(16) NOT NULL DEFAULT ''NONE'' COMMENT ''长期保存状态 NONE/PRESERVED/FAILED'' AFTER `security_level`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'preservation_status');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `op_archive` ADD COLUMN `last_integrity_at` datetime DEFAULT NULL COMMENT ''最近一次完整性巡检时间'' AFTER `preservation_status`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'last_integrity_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `ar_preservation_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `task_no` varchar(64) NOT NULL,
  `scope_year` int DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/DONE/CANCELLED',
  `total_count` int NOT NULL DEFAULT 0,
  `passed_count` int NOT NULL DEFAULT 0,
  `failed_count` int NOT NULL DEFAULT 0,
  `started_by` bigint DEFAULT NULL,
  `started_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `finished_at` datetime DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_task_no` (`tenant_id`,`task_no`),
  KEY `idx_tenant_time` (`tenant_id`,`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='长期保存执行任务';

CREATE TABLE IF NOT EXISTS `ar_preservation_check` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `task_id` bigint NOT NULL,
  `archive_id` bigint NOT NULL,
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `result` varchar(16) NOT NULL COMMENT 'PASS/FAIL',
  `dimensions_json` text COMMENT '元数据/文件/哈希/可读性/四性逐项结果',
  `fail_reason` varchar(500) DEFAULT NULL,
  `checked_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_task` (`tenant_id`,`task_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='长期保存逐卷检查项';

CREATE TABLE IF NOT EXISTS `ar_integrity_inspection` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `task_no` varchar(64) NOT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'DONE',
  `total_count` int NOT NULL DEFAULT 0,
  `matched_count` int NOT NULL DEFAULT 0,
  `mismatched_count` int NOT NULL DEFAULT 0,
  `started_by` bigint DEFAULT NULL,
  `started_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `finished_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_task_no` (`tenant_id`,`task_no`),
  KEY `idx_tenant_time` (`tenant_id`,`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='完整性巡检任务';

CREATE TABLE IF NOT EXISTS `ar_integrity_inspection_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `inspection_id` bigint NOT NULL,
  `archive_id` bigint NOT NULL,
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `result` varchar(16) NOT NULL COMMENT 'MATCH/MISMATCH/SKIP',
  `stored_hash` varchar(128) DEFAULT NULL,
  `actual_hash` varchar(128) DEFAULT NULL,
  `detail` varchar(500) DEFAULT NULL,
  `checked_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_inspection` (`tenant_id`,`inspection_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='完整性巡检明细';

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'PRESERVATION','长期保存','ROOT','/preservation','FolderOpened',62,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='PRESERVATION');

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'INTEGRITY_INSPECTION','完整性巡检','ROOT','/integrity-inspection','Warning',66,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='INTEGRITY_INSPECTION');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','PRESERVATION'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='PRESERVATION');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','INTEGRITY_INSPECTION'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='INTEGRITY_INSPECTION');
