-- =============================================================================
-- 第二轮功能完善 · R03 实体库房盒位操作
-- 说明：新增盒级操作台账与拆封权限点；不修改历史脚本。
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_box_operation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `box_id` bigint NOT NULL,
  `box_no` varchar(64) DEFAULT NULL,
  `action` varchar(16) NOT NULL COMMENT 'SEAL/UNSEAL/MOVE',
  `from_shelf_id` bigint DEFAULT NULL,
  `from_shelf_code` varchar(64) DEFAULT NULL,
  `to_shelf_id` bigint DEFAULT NULL,
  `to_shelf_code` varchar(64) DEFAULT NULL,
  `reason` varchar(500) DEFAULT NULL,
  `operator_id` bigint DEFAULT NULL,
  `acted_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_box` (`tenant_id`,`box_id`),
  KEY `idx_tenant_action_time` (`tenant_id`,`action`,`acted_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案盒级操作台账（封/拆/移库）';

-- 权限点：拆封（仅管理员/安全保密员默认持有）
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:unseal','档案盒拆封','API',45,1,'拆封会破坏封盒完整性，必须记录原因'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:unseal');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:unseal'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:unseal');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'SECURITY_OFFICER','compliance:archive:unseal'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='SECURITY_OFFICER' AND `perm_code`='compliance:archive:unseal');

