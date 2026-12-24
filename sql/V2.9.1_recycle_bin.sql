-- =============================================================================
-- 第三阶段 · 附件回收站（30 天内可恢复）
-- 幂等：列存在检查 + 菜单 WHERE NOT EXISTS；不修改历史脚本。
-- =============================================================================

USE `fssc_archive`;

-- archive_attachment 增加软删除标记
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `archive_attachment` ADD COLUMN `del_flag` int NOT NULL DEFAULT 0 COMMENT ''0=正常 1=回收站''',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'archive_attachment' AND COLUMN_NAME = 'del_flag');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- archive_attachment 增加进入回收站时间
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `archive_attachment` ADD COLUMN `deleted_at` datetime DEFAULT NULL COMMENT ''进入回收站时间''',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'archive_attachment' AND COLUMN_NAME = 'deleted_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`)
SELECT 'archiveRecycle','回收站','ROOT','/recycle','fa-recycle',76
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveRecycle');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','archiveRecycle'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='archiveRecycle');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ARCHIVE_CLERK','archiveRecycle'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ARCHIVE_CLERK' AND `menu_code`='archiveRecycle');
