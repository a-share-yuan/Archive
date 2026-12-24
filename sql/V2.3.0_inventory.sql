-- =============================================================================
-- 第二轮功能完善 · R04 档案盘点
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_inventory_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `task_no` varchar(64) NOT NULL COMMENT '盘点任务号 PD-yyyyMMdd-001',
  `scope_type` varchar(16) NOT NULL COMMENT 'SHELF/BOX',
  `scope_id` bigint NOT NULL COMMENT '库位ID或盒ID',
  `scope_name` varchar(200) DEFAULT NULL COMMENT '库位号/盒号快照',
  `status` varchar(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/DONE/CANCELLED',
  `expected_count` int NOT NULL DEFAULT 0,
  `scanned_count` int NOT NULL DEFAULT 0,
  `present_count` int NOT NULL DEFAULT 0,
  `misplaced_count` int NOT NULL DEFAULT 0,
  `missing_count` int NOT NULL DEFAULT 0,
  `extra_count` int NOT NULL DEFAULT 0,
  `started_by` bigint DEFAULT NULL,
  `started_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `finished_at` datetime DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_task_no` (`tenant_id`,`task_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`,`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案盘点任务';

CREATE TABLE IF NOT EXISTS `ar_inventory_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `task_id` bigint NOT NULL,
  `archive_id` bigint DEFAULT NULL COMMENT '扫描到的卷；多出项也可能有值',
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `expected_box_id` bigint DEFAULT NULL,
  `expected_box_no` varchar(64) DEFAULT NULL,
  `expected_shelf_code` varchar(64) DEFAULT NULL,
  `actual_shelf_code` varchar(64) DEFAULT NULL,
  `result` varchar(16) NOT NULL COMMENT 'PRESENT/MISPLACED/MISSING/EXTRA',
  `scanned_at` datetime DEFAULT NULL,
  `operator_id` bigint DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_task` (`tenant_id`,`task_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案盘点明细';

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'INVENTORY','档案盘点','ROOT','/inventory','List',64,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='INVENTORY');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','INVENTORY'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='INVENTORY');
