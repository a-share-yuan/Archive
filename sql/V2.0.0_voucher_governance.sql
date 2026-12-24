-- =============================================================================
-- V2.0.0 电子凭证治理：票面字段级变更留痕 + 票面/入账一致性比对 + 多因子查重
-- -----------------------------------------------------------------------------
-- 背景：
--   1) 现有 ar_standard_voucher / ar_einvoice 只保存最终值，只能证明「文件哈希没变」，
--      证不了「票面数据没被悄悄改过」→ 补字段级变更链（append-only，行哈希串联）。
--   2) 同一张票可被两次推送关联到两张凭证并分别归档 → 补多因子查重 + 归档闸。
--   3) 票面金额/期间与会计凭证不一致时静默通过 → 补一致性比对结果表 + 归档闸。
--
-- 兼容性：新增列全部带默认值；新增表不改动既有表语义；不建唯一索引（现网可能已有
--   历史重复行，建唯一索引会让迁移直接失败）。查重在服务层做，索引只为查询性能。
-- 信创：本脚本为 MySQL 方言；达梦/人大金仓库请按 V1.9.8 全量 schema 同结构补建。
-- =============================================================================

USE `fssc_archive`;

-- -----------------------------------------------------------------------------
-- 1. 票面字段级变更留痕（追加式哈希链，按「一张凭证」串链）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_voucher_change_log` (
  `id`             BIGINT       PRIMARY KEY AUTO_INCREMENT,
  `tenant_id`      BIGINT       NOT NULL,
  `biz_type`       VARCHAR(32)  NOT NULL COMMENT 'STANDARD_VOUCHER / EINVOICE',
  `biz_id`         BIGINT       NOT NULL COMMENT 'ar_standard_voucher.id / ar_einvoice.id',
  `change_seq`     BIGINT       NOT NULL COMMENT '同一凭证内从 1 递增',
  `field_name`     VARCHAR(64)  NOT NULL COMMENT '字段名（Java 属性名）',
  `field_label`    VARCHAR(64)  NULL     COMMENT '中文字段名，前端直接展示',
  `old_value`      VARCHAR(1024) NULL,
  `new_value`      VARCHAR(1024) NULL,
  `change_reason`  VARCHAR(256) NULL     COMMENT '人工修正必填；系统重推记来源说明',
  `changed_by`     BIGINT       NULL,
  `changed_by_name` VARCHAR(64) NULL,
  `changed_at`     DATETIME(6)  NOT NULL,
  `hash_algorithm` VARCHAR(16)  NOT NULL COMMENT 'SHA256 / SM3（随 archive.crypto.mode）',
  `prev_hash`      CHAR(64)     NOT NULL,
  `row_hash`       CHAR(64)     NOT NULL,
  UNIQUE KEY `uk_voucher_change_seq` (`tenant_id`, `biz_type`, `biz_id`, `change_seq`),
  KEY `idx_voucher_change_time` (`tenant_id`, `biz_type`, `biz_id`, `changed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='票面字段级变更留痕（追加式哈希链）';

-- 追加式约束：已留痕的字段变更不得被改写或删除（与 ar_audit_log_chain 同一把尺）
DROP TRIGGER IF EXISTS `tr_ar_voucher_change_no_update`;
DROP TRIGGER IF EXISTS `tr_ar_voucher_change_no_delete`;
CREATE TRIGGER `tr_ar_voucher_change_no_update` BEFORE UPDATE ON `ar_voucher_change_log`
FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'voucher change log is append-only';
CREATE TRIGGER `tr_ar_voucher_change_no_delete` BEFORE DELETE ON `ar_voucher_change_log`
FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'voucher change log is append-only';

-- -----------------------------------------------------------------------------
-- 2. 票面 / 入账一致性比对结果（每张凭证 × 每条规则一行，重跑即覆盖）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_voucher_reconcile` (
  `id`             BIGINT       PRIMARY KEY AUTO_INCREMENT,
  `tenant_id`      BIGINT       NOT NULL,
  `biz_type`       VARCHAR(32)  NOT NULL,
  `biz_id`         BIGINT       NOT NULL,
  `rule_code`      VARCHAR(32)  NOT NULL COMMENT 'VOUCHER_EXISTS / AMOUNT_MATCH / PERIOD_MATCH',
  `rule_name`      VARCHAR(64)  NOT NULL,
  `expected_value` VARCHAR(256) NULL     COMMENT '应为（凭证侧/规则侧）',
  `actual_value`   VARCHAR(256) NULL     COMMENT '实为（票面侧）',
  `status`         VARCHAR(16)  NOT NULL COMMENT 'PASS / DIFF / SKIP',
  `message`        VARCHAR(512) NULL,
  `checked_at`     DATETIME(6)  NOT NULL,
  `handled_status` VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / CONFIRMED / IGNORED',
  `handled_by`     BIGINT       NULL,
  `handled_at`     DATETIME(6)  NULL,
  `handle_remark`  VARCHAR(256) NULL,
  UNIQUE KEY `uk_voucher_reconcile` (`tenant_id`, `biz_type`, `biz_id`, `rule_code`),
  KEY `idx_voucher_reconcile_status` (`tenant_id`, `status`, `handled_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='票面与入账一致性比对结果';

-- -----------------------------------------------------------------------------
-- 3. 两张凭证表补治理列（查重结论 / 比对结论）
-- -----------------------------------------------------------------------------
ALTER TABLE `ar_standard_voucher`
  ADD COLUMN `dedup_status`       VARCHAR(16) NOT NULL DEFAULT 'NORMAL'
      COMMENT 'NORMAL / SUSPECT / CONFIRMED（人工确认非重复）',
  ADD COLUMN `dedup_hit_id`       BIGINT      NULL COMMENT '命中冲突的 ar_standard_voucher.id',
  ADD COLUMN `dedup_message`      VARCHAR(512) NULL,
  ADD COLUMN `dedup_checked_at`   DATETIME(6) NULL,
  ADD COLUMN `reconcile_status`   VARCHAR(16) NOT NULL DEFAULT 'UNCHECKED'
      COMMENT 'UNCHECKED / MATCH / DIFF / CONFIRMED',
  ADD COLUMN `reconcile_checked_at` DATETIME(6) NULL,
  ADD KEY `idx_sv_dedup` (`tenant_id`, `dedup_status`),
  ADD KEY `idx_sv_ticket` (`tenant_id`, `voucher_kind`, `seller_tin`, `amount`);

ALTER TABLE `ar_einvoice`
  ADD COLUMN `dedup_status`       VARCHAR(16) NOT NULL DEFAULT 'NORMAL'
      COMMENT 'NORMAL / SUSPECT / CONFIRMED（人工确认非重复）',
  ADD COLUMN `dedup_hit_id`       BIGINT      NULL,
  ADD COLUMN `dedup_message`      VARCHAR(512) NULL,
  ADD COLUMN `dedup_checked_at`   DATETIME(6) NULL,
  ADD COLUMN `reconcile_status`   VARCHAR(16) NOT NULL DEFAULT 'UNCHECKED',
  ADD COLUMN `reconcile_checked_at` DATETIME(6) NULL,
  ADD KEY `idx_einv_dedup` (`tenant_id`, `dedup_status`),
  ADD KEY `idx_einv_ticket` (`tenant_id`, `invoice_code`, `invoice_no`, `amount_incl_tax`);

-- -----------------------------------------------------------------------------
-- 4. 存量数据体检（迁移后人工执行，输出「同一票面挂在多张凭证下」的历史行）
-- -----------------------------------------------------------------------------
-- SELECT tenant_id, voucher_kind, voucher_unique_no, COUNT(*) AS n,
--        GROUP_CONCAT(DISTINCT voucher_no ORDER BY voucher_no) AS vouchers
--   FROM ar_standard_voucher
--  WHERE del_flag = 0 AND voucher_unique_no NOT LIKE 'FAILED-%'
--  GROUP BY tenant_id, voucher_kind, voucher_unique_no
-- HAVING n > 1;
