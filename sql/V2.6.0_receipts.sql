-- =============================================================================
-- 第二轮功能完善 · R01 档案接收移交清单
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_archive_receipt` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `receipt_no` varchar(64) NOT NULL COMMENT '接收清单号 RECEIPT-yyyyMMdd-001',
  `from_party` varchar(200) NOT NULL COMMENT '移交部门/人',
  `to_party` varchar(200) NOT NULL COMMENT '接收人/档案室',
  `receipt_date` date NOT NULL COMMENT '接收日期',
  `status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/CONFIRMED',
  `item_count` int NOT NULL DEFAULT 0 COMMENT '总件数',
  `volume_count` int NOT NULL DEFAULT 0 COMMENT '总卷数',
  `remark` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `confirmed_by` bigint DEFAULT NULL,
  `confirmed_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_receipt_no` (`tenant_id`,`receipt_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`,`receipt_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案接收移交清单';

CREATE TABLE IF NOT EXISTS `ar_archive_receipt_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `receipt_id` bigint NOT NULL,
  `seq_no` int NOT NULL,
  `archive_id` bigint DEFAULT NULL,
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `archive_type` varchar(32) DEFAULT NULL,
  `archive_year` int DEFAULT NULL,
  `volume_count` int NOT NULL DEFAULT 1,
  `page_count` int DEFAULT NULL,
  `box_no` varchar(64) DEFAULT NULL,
  `shelf_code` varchar(64) DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_receipt` (`tenant_id`,`receipt_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案接收清单明细';

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:receipt:create','接收清单创建/编辑','API',47,1,'创建、编辑、删除接收清单'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:receipt:create');

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:receipt:confirm','接收清单确认','API',48,1,'确认接收清单并生成交接台账'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:receipt:confirm');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:receipt:create'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:receipt:create');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:receipt:confirm'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:receipt:confirm');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARCHIVE_CLERK','compliance:archive:receipt:create'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARCHIVE_CLERK' AND `perm_code`='compliance:archive:receipt:create');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARCHIVE_CLERK','compliance:archive:receipt:confirm'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARCHIVE_CLERK' AND `perm_code`='compliance:archive:receipt:confirm');

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'RECEIPT','档案接收','ROOT','/receipts','Tickets',58,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='RECEIPT');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','RECEIPT'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='RECEIPT');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ARCHIVE_CLERK','RECEIPT'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ARCHIVE_CLERK' AND `menu_code`='RECEIPT');
