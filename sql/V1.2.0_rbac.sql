-- =============================================================================
-- 会计档案管理系统 —— RBAC 后台管理 / 登录 / 权限 迁移脚本
--
-- 本脚本建 RBAC 后台管理所需的表与种子，
-- 本系统只有档案门户，不含多门户业务耦合。
--
-- 表清单：
--   bcp_portal_user       → sys_user
--   sys_role / sys_menu   → 同名
--   sys_role_menu / sys_user_role → 同名
--   sys_permission 系列   → 同名
--   sys_login_log / sys_security_config / sys_operation_log / sys_password_history → 同名
--   sys_admin_group       → 同名
--
-- 幂等：全部 CREATE TABLE IF NOT EXISTS / INSERT ... SELECT WHERE NOT EXISTS。
-- =============================================================================

USE `fssc_archive`;

-- ---------------------------------------------------------------------------
-- 1. 用户表（对应 bcp_portal_user，去 portal_types/partner_id）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`               BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`         VARCHAR(64)  NOT NULL COMMENT '登录名',
  `password_hash`    VARCHAR(256) NOT NULL COMMENT 'BCrypt 加盐口令',
  `real_name`        VARCHAR(64)  COMMENT '姓名',
  `status`           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
  `tenant_id`        BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
  `data_scope`       INT          NOT NULL DEFAULT 1 COMMENT '数据范围1-5',
  `company_id`       BIGINT       COMMENT '当前纳税主体',
  `dept_id`          BIGINT       COMMENT '部门ID',
  `pwd_updated_time` DATETIME     COMMENT '最近口令更新时间（有效期基准）',
  `fail_count`       INT          NOT NULL DEFAULT 0 COMMENT '连续口令失败次数',
  `locked_until`     DATETIME     COMMENT '锁定截止时间',
  `last_login_time`  DATETIME     COMMENT '最近登录时间',
  `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT NULL,
  `del_flag`         INT          NOT NULL DEFAULT 0,
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户';

-- ---------------------------------------------------------------------------
-- 2. 角色 / 菜单 / 关系表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id`               BIGINT PRIMARY KEY AUTO_INCREMENT,
  `role_code`        VARCHAR(32)  NOT NULL COMMENT '角色编码，ADMIN=内置管理员',
  `role_name`        VARCHAR(64)  NOT NULL,
  `description`      VARCHAR(256),
  `status`           VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
  `builtin`          TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '内置角色禁删禁改编码',
  `role_type`        VARCHAR(16)  NOT NULL DEFAULT 'BUSINESS' COMMENT 'GENERIC=通用角色/BUSINESS=业务角色',
  `parent_role_code` VARCHAR(64)  DEFAULT NULL COMMENT '继承的通用角色编码',
  `org_scope`        VARCHAR(256) DEFAULT NULL COMMENT '组织范围（空=不限）',
  `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT NULL,
  UNIQUE KEY `uk_sys_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统角色';

CREATE TABLE IF NOT EXISTS `sys_menu` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `menu_code`   VARCHAR(64) NOT NULL COMMENT '菜单编码=前端路由 name',
  `menu_name`   VARCHAR(64) NOT NULL,
  `parent_code` VARCHAR(64) NOT NULL DEFAULT 'ROOT',
  `path`        VARCHAR(128) COMMENT '前端路由 path',
  `icon`        VARCHAR(64)  COMMENT '菜单图标（FA 4.7）',
  `sort_no`     INT NOT NULL DEFAULT 100,
  `visible`     TINYINT(1) NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_sys_menu_code` (`menu_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='菜单/权限项';

CREATE TABLE IF NOT EXISTS `sys_role_menu` (
  `id`        BIGINT PRIMARY KEY AUTO_INCREMENT,
  `role_code` VARCHAR(32) NOT NULL,
  `menu_code` VARCHAR(64) NOT NULL,
  UNIQUE KEY `uk_role_menu` (`role_code`, `menu_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-菜单授权';

CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`   VARCHAR(64) NOT NULL,
  `role_code`  VARCHAR(32) NOT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_user_role` (`username`, `role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-角色授权';

-- ---------------------------------------------------------------------------
-- 3. 权限点 / 授权表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_permission` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `perm_code`   VARCHAR(96)  NOT NULL COMMENT '权限码，如 compliance:archive:list',
  `perm_name`   VARCHAR(128) NOT NULL,
  `perm_type`   VARCHAR(16)  NOT NULL DEFAULT 'BUTTON' COMMENT 'MENU/BUTTON/API/FIELD',
  `parent_code` VARCHAR(96)  DEFAULT NULL,
  `url_pattern` VARCHAR(256) DEFAULT NULL COMMENT 'API 权限对应的 URL 模式',
  `http_method` VARCHAR(16)  DEFAULT NULL,
  `field_owner` VARCHAR(64)  DEFAULT NULL,
  `sort_no`     INT NOT NULL DEFAULT 100,
  `builtin`     TINYINT(1) NOT NULL DEFAULT 0,
  `description` VARCHAR(256) DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_sys_permission_code` (`perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='权限点目录';

CREATE TABLE IF NOT EXISTS `sys_role_permission` (
  `id`        BIGINT PRIMARY KEY AUTO_INCREMENT,
  `role_code` VARCHAR(32) NOT NULL,
  `perm_code` VARCHAR(96) NOT NULL,
  UNIQUE KEY `uk_role_perm` (`role_code`, `perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-权限授权';

CREATE TABLE IF NOT EXISTS `sys_user_permission` (
  `id`        BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`  VARCHAR(64) NOT NULL,
  `perm_code` VARCHAR(96) NOT NULL,
  `grant_type` VARCHAR(16) NOT NULL DEFAULT 'ALLOW' COMMENT 'ALLOW/DENY（DENY 恒优先）',
  UNIQUE KEY `uk_user_perm` (`username`, `perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户直授/禁用权限';

-- ---------------------------------------------------------------------------
-- 4. 审计 / 安全配置 / 口令历史
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_login_log` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`    VARCHAR(64) NOT NULL,
  `ip`          VARCHAR(64),
  `result`      VARCHAR(16) NOT NULL COMMENT 'SUCCESS/FAILURE',
  `message`     VARCHAR(256),
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX `idx_login_user` (`username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录日志（SOX C4/C6）';

CREATE TABLE IF NOT EXISTS `sys_security_config` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `config_key`  VARCHAR(64) NOT NULL,
  `config_value` VARCHAR(256) NOT NULL,
  `description` VARCHAR(256),
  UNIQUE KEY `uk_sec_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='安全策略配置（热生效）';

CREATE TABLE IF NOT EXISTS `sys_operation_log` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`    VARCHAR(64),
  `module`      VARCHAR(64),
  `oper_type`   VARCHAR(32),
  `target`      VARCHAR(128),
  `description` VARCHAR(512),
  `ip`          VARCHAR(64),
  `success`     TINYINT(1) NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX `idx_oplog_user` (`username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作审计日志';

CREATE TABLE IF NOT EXISTS `sys_password_history` (
  `id`           BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`     VARCHAR(64) NOT NULL,
  `password_hash` VARCHAR(256) NOT NULL,
  `create_time`  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX `idx_pwd_hist_user` (`username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='口令历史（N次不复用）';

CREATE TABLE IF NOT EXISTS `sys_admin_group` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `group_code`  VARCHAR(64) NOT NULL,
  `group_name`  VARCHAR(128) NOT NULL,
  `admin_level` VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
  `description` VARCHAR(256),
  `builtin`     TINYINT(1) NOT NULL DEFAULT 0,
  UNIQUE KEY `uk_admin_group_code` (`group_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员组';

CREATE TABLE IF NOT EXISTS `sys_admin_group_member` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `group_code` VARCHAR(64) NOT NULL,
  `username`   VARCHAR(64) NOT NULL,
  UNIQUE KEY `uk_admin_group_member` (`group_code`, `username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员组成员';

-- ---------------------------------------------------------------------------
-- 5. 安全配置种子（参数可热改）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.min.length','10','口令最小长度' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.min.length');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.max.length','32','口令最大长度' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.max.length');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.complexity','true','是否要求大小写+数字+符号' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.complexity');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.history.count','5','历史N次不复用' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.history.count');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.expire.days','90','口令有效期天数' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.expire.days');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.remind.days','7','到期提前提醒天数' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.remind.days');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.lock.threshold','5','连续失败锁定阈值' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.lock.threshold');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.lock.minutes','30','锁定时长分钟' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.lock.minutes');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'auth.captcha.enabled','true','登录验证码开关' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='auth.captcha.enabled');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'session.max','3','同账号最大并发会话' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='session.max');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'session.strategy','KICK_OLD','会话超限策略KICK_OLD/REJECT_NEW' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='session.strategy');

-- ---------------------------------------------------------------------------
-- 6. 内置角色 / 管理员组种子
-- ---------------------------------------------------------------------------
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`) SELECT 'ADMIN','系统管理员','内置管理员，全部权限','ACTIVE',1,'GENERIC' WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='ADMIN');
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`) SELECT 'ARCHIVE_CLERK','档案管理员','归档/库位/借阅/销毁日常操作','ACTIVE',1,'BUSINESS' WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='ARCHIVE_CLERK');
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`) SELECT 'ARCHIVE_AUDITOR','审计查询员','只读凭证穿透与取证包','ACTIVE',1,'BUSINESS' WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='ARCHIVE_AUDITOR');

INSERT INTO `sys_admin_group` (`group_code`,`group_name`,`admin_level`,`description`,`builtin`) SELECT 'SYS_ADMIN','系统管理员组','SYSTEM','系统最高管理组',1 WHERE NOT EXISTS (SELECT 1 FROM `sys_admin_group` WHERE `group_code`='SYS_ADMIN');

-- ---------------------------------------------------------------------------
-- 7. 菜单种子（档案系统路由）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'voucherTrace','凭证穿透','ROOT','/voucher/trace','fa-search',10 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='voucherTrace');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'lifecycle','生命周期工作台','ROOT','/lifecycle','fa-tasks',20 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='lifecycle');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveFiling','归档整理','ROOT','/archive/filing','fa-archive',30 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveFiling');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveLibrary','档案库','ROOT','/archive/library','fa-book',40 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveLibrary');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveAccess','借阅利用','ROOT','/archive/access','fa-exchange',50 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveAccess');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveDestroy','鉴定销毁','ROOT','/archive/destroy','fa-trash',60 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveDestroy');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'shelf','库位与档案盒','ROOT','/shelf','fa-building-o',70 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='shelf');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'rule','归档规则','ROOT','/rule','fa-cog',80 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='rule');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysUser','用户管理','SYS','/sys/user','fa-users',90 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysUser');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysRole','角色管理','SYS','/sys/role','fa-user-secret',100 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysRole');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysMenu','菜单管理','SYS','/sys/menu','fa-bars',110 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysMenu');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysPermission','权限点管理','SYS','/sys/permission','fa-key',120 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysPermission');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysLoginLog','登录日志','SYS','/sys/login-log','fa-history',130 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysLoginLog');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'SYS','系统管理','ROOT','/sys','fa-cogs',900 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='SYS');

-- ---------------------------------------------------------------------------
-- 8. 权限点种子（与 archive 现有 @RequiresPerm 权限码一致 + 后台管理）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:list','档案查看','API',10,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:create','档案归档/编辑','API',20,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:create');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:archive','档案正式归档','API',30,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:archive');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:destroy','档案销毁','API',40,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:destroy');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archiveaccess:list','借阅查看','API',50,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archiveaccess:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archiveaccess:request','借阅申请','API',60,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archiveaccess:request');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archiveaccess:approve','借阅审批','API',70,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archiveaccess:approve');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archivedestroy:list','销毁鉴定查看','API',80,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archivedestroy:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:user:list','用户管理','API',200,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:user:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:role:list','角色管理','API',210,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:role:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:menu:list','菜单管理','API',220,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:menu:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:permission:list','权限点管理','API',230,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:permission:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:loginlog:list','登录日志查询','API',240,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:loginlog:list');

-- ---------------------------------------------------------------------------
-- 9. 管理员种子账号（首次登录后必须修改初始口令）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_user` (`username`,`password_hash`,`real_name`,`status`,`tenant_id`,`data_scope`,`pwd_updated_time`)
SELECT 'admin','$2a$10$RDjVKnnI1HG7.H14XF/EN.4AmCeI0C.4T5htqn5viSAn/nJIZCYwu','系统管理员','ACTIVE',1,1,NOW()
WHERE NOT EXISTS (SELECT 1 FROM `sys_user` WHERE `username`='admin');

INSERT INTO `sys_user_role` (`username`,`role_code`) SELECT 'admin','ADMIN' WHERE NOT EXISTS (SELECT 1 FROM `sys_user_role` WHERE `username`='admin' AND `role_code`='ADMIN');
INSERT INTO `sys_admin_group_member` (`group_code`,`username`) SELECT 'SYS_ADMIN','admin' WHERE NOT EXISTS (SELECT 1 FROM `sys_admin_group_member` WHERE `group_code`='SYS_ADMIN' AND `username`='admin');

-- 管理员全部菜单（含系统管理）
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'ADMIN',`menu_code` FROM `sys_menu` WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`=`sys_menu`.`menu_code`);

-- 档案管理员：业务菜单
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'ARCHIVE_CLERK',m.`menu_code` FROM `sys_menu` m WHERE m.`menu_code` IN ('voucherTrace','lifecycle','archiveFiling','archiveLibrary','archiveAccess','archiveDestroy','shelf','rule') AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_code`='ARCHIVE_CLERK' AND rm.`menu_code`=m.`menu_code`);
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'ARCHIVE_CLERK',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` LIKE 'compliance:%' AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='ARCHIVE_CLERK' AND rp.`perm_code`=p.`perm_code`);

-- 审计查询员：只读菜单 + 只读权限
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'ARCHIVE_AUDITOR',m.`menu_code` FROM `sys_menu` m WHERE m.`menu_code` IN ('voucherTrace','archiveLibrary') AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_code`='ARCHIVE_AUDITOR' AND rm.`menu_code`=m.`menu_code`);
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'ARCHIVE_AUDITOR',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` IN ('compliance:archive:list','compliance:archiveaccess:list','compliance:archivedestroy:list') AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='ARCHIVE_AUDITOR' AND rp.`perm_code`=p.`perm_code`);

-- ---------------------------------------------------------------------------
-- 10. 核验输出
-- ---------------------------------------------------------------------------
SELECT 'RBAC tables' AS item, COUNT(*) AS cnt FROM information_schema.tables WHERE TABLE_SCHEMA='fssc_archive' AND TABLE_NAME LIKE 'sys_%';
SELECT 'admin user' AS item, username, status FROM sys_user WHERE username='admin';
SELECT 'roles' AS item, COUNT(*) AS cnt FROM sys_role;
SELECT 'menus' AS item, COUNT(*) AS cnt FROM sys_menu;
SELECT 'permissions' AS item, COUNT(*) AS cnt FROM sys_permission;
