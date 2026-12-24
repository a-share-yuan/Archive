USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_audit_log_chain` (
  `id`            BIGINT PRIMARY KEY AUTO_INCREMENT,
  `tenant_id`     BIGINT NOT NULL,
  `chain_seq`     BIGINT NOT NULL COMMENT '租户内序号，0为创世锚点',
  `event_type`    VARCHAR(32) NOT NULL COMMENT 'GENESIS/OPERATION',
  `username`      VARCHAR(64) NOT NULL,
  `module`        VARCHAR(64) NOT NULL,
  `oper_type`     VARCHAR(32) NOT NULL,
  `target`        VARCHAR(512) NULL,
  `description`   VARCHAR(1024) NULL,
  `ip`            VARCHAR(64) NULL,
  `success`       TINYINT(1) NOT NULL DEFAULT 1,
  `error_message` VARCHAR(1024) NULL,
  `prev_hash`     CHAR(64) NOT NULL,
  `row_hash`      CHAR(64) NOT NULL,
  `signature`     CHAR(64) NOT NULL COMMENT 'HMAC-SHA256',
  `create_time`   DATETIME(6) NOT NULL,
  UNIQUE KEY `uk_audit_chain_seq` (`tenant_id`, `chain_seq`),
  KEY `idx_audit_chain_time` (`tenant_id`, `create_time`, `id`),
  KEY `idx_audit_chain_user` (`tenant_id`, `username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='追加式操作审计哈希链';

DROP TRIGGER IF EXISTS `tr_ar_audit_chain_no_update`;
DROP TRIGGER IF EXISTS `tr_ar_audit_chain_no_delete`;
CREATE TRIGGER `tr_ar_audit_chain_no_update` BEFORE UPDATE ON `ar_audit_log_chain`
FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit chain is append-only';
CREATE TRIGGER `tr_ar_audit_chain_no_delete` BEFORE DELETE ON `ar_audit_log_chain`
FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit chain is append-only';

INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`)
SELECT 'SECURITY_OFFICER','安全保密员','账号安全策略与口令重置，不得兼任系统管理员或安全审计员','ACTIVE',1,'GENERIC'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='SECURITY_OFFICER');
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`)
SELECT 'SECURITY_AUDITOR','安全审计员','只读查询并验证操作审计哈希链，不得兼任其他安全角色','ACTIVE',1,'GENERIC'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='SECURITY_AUDITOR');

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:security:manage','安全保密管理','API',250,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:security:manage');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:audit:list','操作审计查询','API',260,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:audit:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:audit:verify','审计链完整性验证','API',270,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:audit:verify');

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'securityAudit','操作审计','ROOT','/security/audit','fa-shield',850 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='securityAudit');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'SECURITY_OFFICER',m.`menu_code` FROM `sys_menu` m WHERE m.`menu_code` IN ('SYS','sysUser','sysLoginLog') AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_code`='SECURITY_OFFICER' AND rm.`menu_code`=m.`menu_code`);
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'SECURITY_OFFICER',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` IN ('sys:user:list','sys:role:list','sys:loginlog:list','sys:security:manage') AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='SECURITY_OFFICER' AND rp.`perm_code`=p.`perm_code`);
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'SECURITY_AUDITOR','securityAudit' WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='SECURITY_AUDITOR' AND `menu_code`='securityAudit');
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'SECURITY_AUDITOR',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` IN ('sys:audit:list','sys:audit:verify') AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='SECURITY_AUDITOR' AND rp.`perm_code`=p.`perm_code`);
