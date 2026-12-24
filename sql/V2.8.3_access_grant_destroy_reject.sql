-- =============================================================================
-- V2.8.3  调阅“授予访问”独立闸门 + 销毁驳回原因
--
-- 背景（缺陷台账 2026-12-14）：
--   · D-5  【授予访问】原本只写 accessed_at，不改可读性，审批通过即可读文件，
--          页面按钮形同装饰。现落 granted_at/granted_by 作为取阅硬闸门。
--   · O-05 销毁申请驳回只有结论没有原因，审计链缺少关键判断依据。
--          现新增 reject_reason，驳回时由服务层强制非空（≥5 字）。
--
-- 前置：V1.0.0_archive_baseline.sql（两表已建）、V1.9.9（approval_remark）
-- 幂等策略：不用存储过程（业务账号 archive_app 无 ALTER ROUTINE 权限），
--          改为 information_schema 判断 + 动态 SQL；重复执行不会报错。
-- 回滚：ALTER TABLE `archive_access_log` DROP COLUMN `granted_at`, DROP COLUMN `granted_by`;
--       ALTER TABLE `archive_destroy_approval` DROP COLUMN `reject_reason`;
-- =============================================================================

USE `fssc_archive`;

-- 1. 调阅：授予访问时间与授予人
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'archive_access_log' AND COLUMN_NAME = 'granted_at') = 0,
  'ALTER TABLE `archive_access_log` ADD COLUMN `granted_at` DATETIME DEFAULT NULL COMMENT ''授予访问时间（审批通过≠可读，授予后取阅端点才放行）'' AFTER `accessed_at`',
  'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'archive_access_log' AND COLUMN_NAME = 'granted_by') = 0,
  'ALTER TABLE `archive_access_log` ADD COLUMN `granted_by` BIGINT DEFAULT NULL COMMENT ''授予人ID（sys_user.id）'' AFTER `granted_at`',
  'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. 销毁：否决原因
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'archive_destroy_approval' AND COLUMN_NAME = 'reject_reason') = 0,
  'ALTER TABLE `archive_destroy_approval` ADD COLUMN `reject_reason` VARCHAR(500) DEFAULT NULL COMMENT ''否决原因（驳回时必填，≥5 字）'' AFTER `approved_at`',
  'DO 0');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. 存量回填：历史已批准且已实际取阅的调阅单视为已授予，避免新闸门把既有记录全部锁死。
--    只回填 accessed_at 非空的 APPROVED 行（确实发生过取阅），其余保持未授予，按新规则重新授予。
UPDATE `archive_access_log`
SET `granted_at` = `accessed_at`,
    `granted_by` = `approver_id`
WHERE `approval_status` = 'APPROVED'
  AND `accessed_at` IS NOT NULL
  AND `granted_at` IS NULL;
