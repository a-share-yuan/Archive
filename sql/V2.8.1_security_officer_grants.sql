-- =============================================================================
-- V2.8.1  安全保密员（SECURITY_OFFICER）两条授权补登
--
-- 背景：`compliance:archive:list`（档案查看）与 `sys:user:update`（用户编辑）
--       这两条 SECURITY_OFFICER 授权曾只在库中手工维护、无脚本出处；
--       补登前两库 sys_role_permission 相差 2 行，即上述两条授权。


--
-- 前置：V1.2.0_rbac.sql            —— 建权限点 compliance:archive:list
--       V2.4.0_security_levels.sql —— 建权限点 sys:user:update（并授 ADMIN）
--
-- 幂等策略：INSERT ... WHERE NOT EXISTS；本文件可重复执行。
-- 只新增授权行，不删除、不改写任何既有行。
-- =============================================================================

USE `fssc_archive`;

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'SECURITY_OFFICER','compliance:archive:list'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='SECURITY_OFFICER' AND `perm_code`='compliance:archive:list');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'SECURITY_OFFICER','sys:user:update'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='SECURITY_OFFICER' AND `perm_code`='sys:user:update');
