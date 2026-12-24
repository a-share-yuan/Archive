-- =============================================================================
-- V2.9.2  本机归档审批（ar_archive_approval）
--
-- 背景（2026-12-16 真跑阻塞）：
--   3.8 现场两卷（00-01-2026-10Y-0015、00-01-2026-30Y-0009）停在「归档中」，
--   审批任务挂在外部会计系统 FSSC 的待办里，档案系统页面只有【前往处理】，
--   没有本机「通过/驳回」入口 ⇒ 系统集成模式为 stub 时整条归档链无法办结，
--   也无人能在本机核对审批依据。
--
-- 本次改动：
--   ① 新建 ar_archive_approval：归档审批单（轮次、结论、审批人、意见、来源）。
--      「执行归档」同事务开单；本机审批与外部 FSSC 回调共用同一落点。
--   ② 权限点 compliance:archive:approve（归档审批），授予 ADMIN 与归档复核岗
--      ARC_T_FLOW_APPROVER；审批人须能打开「归档整理」页核对卷内件，故同批
--      补授 compliance:archive:list 与 archiveFiling 菜单（此前该角色只有档案库）。
--   ③ 存量回填：当前处于 ARCHIVING 的卷各补一张第 1 轮 PENDING 审批单，
--      避免升级后存量在途卷没有审批单可办。
--
-- 前置：V1.0.0_archive_baseline.sql（op_archive）、V1.2.0_rbac.sql（RBAC 四表）
-- 幂等策略：CREATE TABLE IF NOT EXISTS + INSERT ... WHERE NOT EXISTS，可重复执行。
-- 回滚：DROP TABLE `ar_archive_approval`; 并删除本次新增的权限/授权/菜单授权行。
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_archive_approval` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_id` BIGINT NOT NULL COMMENT '案卷ID（op_archive.id）',
  `round_no` INT NOT NULL DEFAULT 1 COMMENT '审批轮次：同一卷每次执行归档加 1',
  `status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待审批/APPROVED通过/REJECTED驳回',
  `applicant_id` BIGINT DEFAULT NULL COMMENT '归档发起人（立卷人）userId，用于职责分离：本人不得审批本人发起',
  `approver_id` BIGINT DEFAULT NULL COMMENT '审批人 userId',
  `approver_name` VARCHAR(64) DEFAULT NULL COMMENT '审批人姓名快照（人员改名后审批留痕不变）',
  `decided_at` DATETIME DEFAULT NULL COMMENT '审批结论时间',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '审批意见（驳回时必填，不少于 5 字）',
  `source_type` VARCHAR(16) NOT NULL DEFAULT 'LOCAL' COMMENT '结论来源：LOCAL 本机审批 / FSSC 会计系统流程回调',
  `proc_inst_id` VARCHAR(64) DEFAULT NULL COMMENT '会计系统 FM_ARCHIVE 流程实例号（本机模式为空）',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_archive_round` (`archive_id`,`round_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='归档审批单（本机审批与外部流程回调共用同一结论落点）';

-- ① 权限点：归档审批
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:approve','归档审批','API',45,1,'审批归档申请：通过即定稿归档，驳回退回待归档'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:approve');

-- ② 角色授权：管理员 + 归档复核岗（ARC_T_FLOW_APPROVER）
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:approve'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:approve');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARC_T_FLOW_APPROVER','compliance:archive:approve'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARC_T_FLOW_APPROVER' AND `perm_code`='compliance:archive:approve');

-- 审批人必须先能看卷（查看是审批的前置）：补查看权限与「归档整理」菜单
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARC_T_FLOW_APPROVER','compliance:archive:list'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARC_T_FLOW_APPROVER' AND `perm_code`='compliance:archive:list');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ARC_T_FLOW_APPROVER','archiveFiling'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ARC_T_FLOW_APPROVER' AND `menu_code`='archiveFiling');

-- ③ 存量回填：升级时仍在「归档中」的卷补一张第 1 轮待审批单（已有审批单的卷不重复补）
INSERT INTO `ar_archive_approval`
  (`tenant_id`,`archive_id`,`round_no`,`status`,`applicant_id`,`source_type`,`create_time`)
SELECT a.`tenant_id`, a.`id`, 1, 'PENDING', a.`filing_user_id`, 'LOCAL',
       COALESCE(a.`filing_time`, a.`create_time`, CURRENT_TIMESTAMP)
FROM `op_archive` a
WHERE a.`archive_status` = 'ARCHIVING'
  AND a.`del_flag` = 0
  AND NOT EXISTS (SELECT 1 FROM `ar_archive_approval` x WHERE x.`archive_id` = a.`id`);

-- 核验输出
SELECT 'ar_archive_approval' AS item, COUNT(*) AS cnt FROM `ar_archive_approval`;
SELECT 'pending_approval' AS item, COUNT(*) AS cnt FROM `ar_archive_approval` WHERE `status`='PENDING';
