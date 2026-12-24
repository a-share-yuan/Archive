-- =============================================================================
-- 安全保密员（SECURITY_OFFICER）两条授权补登（DM8 一次性脚本）
--
-- 背景：compliance:archive:list（档案查看）与 sys:user:update（用户编辑）
--       这两条 SECURITY_OFFICER 授权曾只在库中手工维护、无脚本出处；
--       现由 V2.8.1_security_officer_grants.sql 正式补登，信创线同步。
--       按版本号幂等执行。
--
--       注意：sys:user:update 权限点在本线从未种子化（V2.4.0 信创脚本只做了
--       ALTER/CREATE，没搬 RBAC 数据），所以本脚本先补权限点、再授权，
--       避免往 sys_role_permission 写孤儿行。
--
-- 幂等策略：INSERT ... WHERE NOT EXISTS；本文件可重复执行。
-- 只新增行，不删除、不改写任何既有行。
-- =============================================================================

-- 1. 权限点（取值与 MySQL V2.4.0_security_levels.sql 一致）
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin,description)
SELECT 'sys:user:update','用户编辑','API',23,1,'维护用户资料与密级' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:user:update');

-- 2. 授权（从 sys_permission 取，权限点不存在就不会产生孤儿行）
INSERT INTO sys_role_permission (role_code,perm_code)
SELECT 'SECURITY_OFFICER',p.perm_code FROM sys_permission p
WHERE p.perm_code IN ('compliance:archive:list','sys:user:update')
AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp WHERE rp.role_code='SECURITY_OFFICER' AND rp.perm_code=p.perm_code);
