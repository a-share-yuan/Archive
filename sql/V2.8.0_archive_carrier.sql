-- =============================================================================
-- V2.8.0  会计档案载体件（电子原件 / 纸质原件 / 纸质副本 / 数字化副本）
--
-- 设计文档：docs/载体件模型方案-20261212.md
-- 前置：V1.0.0 ~ V2.7.0 已执行
--
-- 幂等策略：CREATE TABLE IF NOT EXISTS + INSERT ... WHERE NOT EXISTS；
-- 本文件可重复执行。
--
-- 说明：
--   1. 卷级 op_archive.carrier_type 继续表示“原件载体”；
--      op_archive.box_id 只镜像 PAPER / ORIGINAL 载体件的盒位。
--   2. 电子卷历史装盒记录迁移为 PAPER / PRINT_COPY（待核实后可由界面撤销），
--      不删除 ar_boxing 留痕，不修改 ar_archive_box.volume_count。
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `op_archive_carrier` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_id` bigint NOT NULL COMMENT '所属案卷 op_archive.id',
  `carrier_type` varchar(16) NOT NULL COMMENT '载体类型:ELECTRONIC/PAPER',
  `carrier_role` varchar(24) NOT NULL COMMENT '载体角色:ORIGINAL原件/PRINT_COPY纸质副本/DIGITIZED_COPY数字化副本',
  `box_id` bigint DEFAULT NULL COMMENT '档案盒ID（仅PAPER）',
  `storage_system` varchar(128) DEFAULT NULL COMMENT '电子载体：存储系统',
  `storage_path` varchar(512) DEFAULT NULL COMMENT '电子载体：存储路径/对象前缀',
  `backup_media_no` varchar(128) DEFAULT NULL COMMENT '电子载体：备份介质编号',
  `backup_cycle` varchar(64) DEFAULT NULL COMMENT '电子载体：备份周期',
  `linked_carrier_id` bigint DEFAULT NULL COMMENT '副本指向的原件载体件ID',
  `status` varchar(24) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE生效/PENDING_CONFIRM待核实/WITHDRAWN已撤销',
  `remark` varchar(500) DEFAULT NULL,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_archive_type_role` (`tenant_id`,`archive_id`,`carrier_type`,`carrier_role`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_box` (`tenant_id`,`box_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='案卷载体件（电子/纸质、原件/副本）';

-- 1. 纸质卷：回填 PAPER / ORIGINAL（盒位取卷级镜像）
INSERT INTO `op_archive_carrier`
  (`tenant_id`,`archive_id`,`carrier_type`,`carrier_role`,`box_id`,`status`,`create_time`,`update_time`)
SELECT a.`tenant_id`, a.`id`, 'PAPER', 'ORIGINAL', a.`box_id`, 'ACTIVE', NOW(), NOW()
  FROM `op_archive` a
 WHERE a.`del_flag` = 0
   AND a.`carrier_type` = 'PAPER'
   AND NOT EXISTS (
     SELECT 1 FROM `op_archive_carrier` c
      WHERE c.`tenant_id` = a.`tenant_id`
        AND c.`archive_id` = a.`id`
        AND c.`carrier_type` = 'PAPER'
        AND c.`carrier_role` = 'ORIGINAL');

-- 2. 电子卷：回填 ELECTRONIC / ORIGINAL
INSERT INTO `op_archive_carrier`
  (`tenant_id`,`archive_id`,`carrier_type`,`carrier_role`,`storage_system`,`status`,`create_time`,`update_time`)
SELECT a.`tenant_id`, a.`id`, 'ELECTRONIC', 'ORIGINAL', '本系统电子档案库', 'ACTIVE', NOW(), NOW()
  FROM `op_archive` a
 WHERE a.`del_flag` = 0
   AND a.`carrier_type` = 'ELECTRONIC'
   AND NOT EXISTS (
     SELECT 1 FROM `op_archive_carrier` c
      WHERE c.`tenant_id` = a.`tenant_id`
        AND c.`archive_id` = a.`id`
        AND c.`carrier_type` = 'ELECTRONIC'
        AND c.`carrier_role` = 'ORIGINAL');

-- 3. 历史“电子卷 + 装盒”数据：迁移为纸质副本载体件，卷级盒位清空
INSERT INTO `op_archive_carrier`
  (`tenant_id`,`archive_id`,`carrier_type`,`carrier_role`,`box_id`,`status`,`remark`,`create_time`,`update_time`)
SELECT a.`tenant_id`, a.`id`, 'PAPER', 'PRINT_COPY', a.`box_id`, 'ACTIVE',
       '历史装盒记录迁移：请核实是否存在纸质副本，不存在可撤销',
       NOW(), NOW()
  FROM `op_archive` a
 WHERE a.`del_flag` = 0
   AND a.`carrier_type` = 'ELECTRONIC'
   AND a.`box_id` IS NOT NULL
   AND NOT EXISTS (
     SELECT 1 FROM `op_archive_carrier` c
      WHERE c.`tenant_id` = a.`tenant_id`
        AND c.`archive_id` = a.`id`
        AND c.`carrier_type` = 'PAPER'
        AND c.`carrier_role` = 'PRINT_COPY');

-- 回填副本与电子原件的关联
UPDATE `op_archive_carrier` pc
  JOIN `op_archive_carrier` oc
    ON oc.`tenant_id` = pc.`tenant_id`
   AND oc.`archive_id` = pc.`archive_id`
   AND oc.`carrier_type` = 'ELECTRONIC'
   AND oc.`carrier_role` = 'ORIGINAL'
   SET pc.`linked_carrier_id` = oc.`id`
 WHERE pc.`carrier_type` = 'PAPER'
   AND pc.`carrier_role` = 'PRINT_COPY'
   AND pc.`linked_carrier_id` IS NULL;

UPDATE `op_archive`
   SET `box_id` = NULL
 WHERE `del_flag` = 0
   AND `carrier_type` = 'ELECTRONIC'
   AND `box_id` IS NOT NULL;
