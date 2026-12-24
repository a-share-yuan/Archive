-- =============================================================================
-- 第二轮功能完善 · R02 报表与清册
-- 说明：只新增脚本，不修改历史脚本；全部语句可重复执行。
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_report_file` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `report_type` varchar(32) NOT NULL COMMENT 'TRANSFER_LIST/HOLDING_LIST/DESTROY_LIST/ANNUAL',
  `report_no` varchar(64) NOT NULL COMMENT '清册编号',
  `title` varchar(200) NOT NULL COMMENT '清册标题',
  `params_json` text COMMENT '生成条件快照（年度、日期区间、批次号等）',
  `row_count` int NOT NULL DEFAULT 0,
  `file_name` varchar(255) DEFAULT NULL,
  `file_path` varchar(500) DEFAULT NULL COMMENT '服务端落盘路径',
  `file_hash` varchar(128) DEFAULT NULL,
  `format` varchar(16) NOT NULL DEFAULT 'CSV' COMMENT 'CSV/PDF',
  `generated_by` bigint DEFAULT NULL,
  `generated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_report_no` (`tenant_id`,`report_no`),
  KEY `idx_tenant_type_time` (`tenant_id`,`report_type`,`generated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='清册/报表生成记录';

-- 菜单种子：报表中心
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'REPORT_CENTER','报表中心','ROOT','/reports','DataAnalysis',60,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='REPORT_CENTER');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','REPORT_CENTER'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='REPORT_CENTER');
