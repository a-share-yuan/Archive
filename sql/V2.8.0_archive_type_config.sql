-- =============================================================================
-- 会计档案管理系统 —— 档案类型可配置化迁移脚本
--
-- 新增 sys_archive_type 表，将原本硬编码在后端 ArchiveService.ARCHIVE_TYPES
-- 和前端 6+ 个 Vue 文件中的档案类型统一收口到数据库管理。
--
-- 幂等：CREATE TABLE IF NOT EXISTS / INSERT ... SELECT WHERE NOT EXISTS。
-- =============================================================================

USE `fssc_archive`;

-- ---------------------------------------------------------------------------
-- 1. 档案类型配置表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_archive_type` (
  `id`          BIGINT       PRIMARY KEY AUTO_INCREMENT,
  `type_code`   VARCHAR(32)  NOT NULL COMMENT '类型编码（大写英文，如 BILL / VOUCHER）',
  `label`       VARCHAR(64)  NOT NULL COMMENT '显示名称（中文）',
  `sort_order`  INT          NOT NULL DEFAULT 100 COMMENT '排序号，越小越靠前',
  `enabled`     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1=启用 0=禁用',
  `builtin`     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '内置类型禁删（与后端白名单同步）',
  `tenant_id`   BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     DEFAULT NULL,
  UNIQUE KEY `uk_archive_type_code` (`type_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案类型配置（替代硬编码 ARCHIVE_TYPES）';

-- ---------------------------------------------------------------------------
-- 2. 初始数据：从后端 ArchiveService.ARCHIVE_TYPES 白名单同步
--    builtin=1 标记为内置，禁止删除；标签取各页面最常用的中文名称。
-- ---------------------------------------------------------------------------
INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'BILL', '业务单据', 10, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'BILL');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'VOUCHER', '会计凭证', 20, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'VOUCHER');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'EXPENSE', '费用报销', 30, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'EXPENSE');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'PAYMENT', '付款凭证', 40, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'PAYMENT');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'CONTRACT', '合同', 50, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'CONTRACT');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'INVOICE', '发票', 60, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'INVOICE');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'REPORT', '报表', 70, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'REPORT');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'LEDGER', '会计账簿', 80, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'LEDGER');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'BANK_SLIP', '银行回单', 90, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'BANK_SLIP');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'SUPPLIER', '供应商载体', 100, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'SUPPLIER');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'OTHER', '其他', 999, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'OTHER');