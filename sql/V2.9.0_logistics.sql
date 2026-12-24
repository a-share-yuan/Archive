-- =============================================================================
-- 第二阶段 · 实物物流闭环（MySQL 8）
-- 幂等：CREATE TABLE IF NOT EXISTS / INSERT ... WHERE NOT EXISTS
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_logistics` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `logistics_no` varchar(64) NOT NULL COMMENT '物流单号 WL-yyyyMMdd-001',
  `biz_type` varchar(16) NOT NULL DEFAULT 'BORROW' COMMENT 'BORROW/HANDOVER/DESTROY',
  `biz_id` bigint DEFAULT NULL COMMENT '关联业务单据ID',
  `archive_id` bigint NOT NULL COMMENT '关联案卷ID',
  `archive_no` varchar(64) DEFAULT NULL COMMENT '关联案卷号快照',
  `carrier` varchar(32) NOT NULL DEFAULT 'OTHER' COMMENT '承运商代码：SF/EMS/ZTO/YTO/STO/BEST/OTHER',
  `waybill_no` varchar(64) DEFAULT NULL COMMENT '快递运单号',
  `sender` varchar(100) NOT NULL COMMENT '寄件人/移交方',
  `receiver` varchar(100) NOT NULL COMMENT '收件人/接收方',
  `from_location` varchar(255) DEFAULT NULL COMMENT '寄出地点',
  `to_location` varchar(255) DEFAULT NULL COMMENT '收件地点',
  `status` varchar(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/PICKED/IN_TRANSIT/SIGNED/REJECTED/RETURNED',
  `signer` varchar(100) DEFAULT NULL COMMENT '签收人',
  `signed_at` datetime DEFAULT NULL COMMENT '签收时间',
  `trace_json` text DEFAULT NULL COMMENT '轨迹事件JSON数组',
  `remark` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_logistics_no` (`tenant_id`,`logistics_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`),
  KEY `idx_tenant_waybill` (`tenant_id`,`waybill_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='实物档案物流单';

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`)
SELECT 'archiveLogistics','实物物流','ROOT','/logistics','fa-truck',75
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveLogistics');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','archiveLogistics'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='archiveLogistics');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ARCHIVE_CLERK','archiveLogistics'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ARCHIVE_CLERK' AND `menu_code`='archiveLogistics');
