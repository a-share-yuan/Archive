-- =============================================================================
-- V2.8.2  档案整编员补授借阅查看（compliance:archiveaccess:list）
--
-- 背景：手册 A5.12～A5.18 要求档案整编员（ARC_T_ARCHIVER / 陈岚）在生命周期
--       「利用」页选择已批准的实物调阅申请并登记借出/归还。该选择列表走
--       /api/tenant/archive/access/**，需要 compliance:archiveaccess:list；
--       3.8 真跑时 ARC_T_ARCHIVER 只有 archive:list/create/archive 与附件权限，
--       导致「借阅利用」页与实物借出选择器均报缺少权限。
--
-- 前置：V1.2.0_rbac.sql —— 建权限点 compliance:archiveaccess:list
--
-- 幂等策略：INSERT ... WHERE NOT EXISTS；本文件可重复执行。
-- 只新增授权行，不删除、不改写任何既有行。
-- =============================================================================

USE `fssc_archive`;

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARC_T_ARCHIVER','compliance:archiveaccess:list'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARC_T_ARCHIVER' AND `perm_code`='compliance:archiveaccess:list');
