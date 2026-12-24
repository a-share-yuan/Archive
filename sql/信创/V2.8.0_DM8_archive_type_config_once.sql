-- =============================================================================
-- V2.8.0 档案类型可配置化（DM8 一次性脚本）
--
-- 与 MySQL 版 sql/V2.8.0_archive_type_config.sql 语义一致：
--   新增 sys_archive_type，把原本硬编码在后端 ArchiveService.ARCHIVE_TYPES
--   与前端各页面里的档案类型收口到数据库管理；11 条内置类型 builtin=1 禁删。
--
-- 方言口径（对齐本目录既有脚本）：
--   id 用 IDENTITY(1,1)；布尔列用 SMALLINT；时间列用 datetime；
--   唯一键用独立 CREATE UNIQUE INDEX；注释用 COMMENT ON 语句；
--   纯字面量 SELECT 带 FROM DUAL（对 V1.9.8_DM8_archive_seed.sql:148）。
-- =============================================================================

CREATE TABLE sys_archive_type (
  id BIGINT IDENTITY(1,1) NOT NULL,
  type_code varchar(32) NOT NULL,
  label varchar(64) NOT NULL,
  sort_order int DEFAULT '100' NOT NULL,
  enabled SMALLINT DEFAULT '1' NOT NULL,
  builtin SMALLINT DEFAULT '0' NOT NULL,
  tenant_id BIGINT DEFAULT '1' NOT NULL,
  create_time datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  update_time datetime DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE UNIQUE INDEX uk_archive_type_code ON sys_archive_type (type_code);

COMMENT ON TABLE sys_archive_type IS '档案类型配置（替代硬编码 ARCHIVE_TYPES）';
COMMENT ON COLUMN sys_archive_type.type_code IS '类型编码（大写英文，如 BILL / VOUCHER）';
COMMENT ON COLUMN sys_archive_type.label IS '显示名称（中文）';
COMMENT ON COLUMN sys_archive_type.sort_order IS '排序号，越小越靠前';
COMMENT ON COLUMN sys_archive_type.enabled IS '1=启用 0=禁用';
COMMENT ON COLUMN sys_archive_type.builtin IS '内置类型禁删（与后端白名单同步）';
COMMENT ON COLUMN sys_archive_type.tenant_id IS '租户ID';

-- ---------------------------------------------------------------------------
-- 初始数据：从后端 ArchiveService.ARCHIVE_TYPES 白名单同步
-- 幂等：INSERT ... WHERE NOT EXISTS，可重复执行；只增行，不改写既有行。
-- ---------------------------------------------------------------------------
INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'BILL','业务单据',10,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='BILL');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'VOUCHER','会计凭证',20,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='VOUCHER');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'EXPENSE','费用报销',30,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='EXPENSE');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'PAYMENT','付款凭证',40,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='PAYMENT');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'CONTRACT','合同',50,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='CONTRACT');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'INVOICE','发票',60,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='INVOICE');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'REPORT','报表',70,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='REPORT');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'LEDGER','会计账簿',80,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='LEDGER');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'BANK_SLIP','银行回单',90,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='BANK_SLIP');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'SUPPLIER','供应商载体',100,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='SUPPLIER');

INSERT INTO sys_archive_type (type_code,label,sort_order,enabled,builtin)
SELECT 'OTHER','其他',999,1,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_archive_type WHERE type_code='OTHER');
