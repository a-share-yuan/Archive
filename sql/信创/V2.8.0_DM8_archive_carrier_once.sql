-- =============================================================================
-- V2.8.0 会计档案载体件（DM8 一次性脚本）
--
-- 设计文档：docs/载体件模型方案-20261212.md
-- 与 MySQL 版 sql/V2.8.0_archive_carrier.sql 语义一致：
--   卷级 op_archive.carrier_type 仍表示“原件载体”，box_id 只镜像 PAPER/ORIGINAL；
--   电子卷历史装盒记录迁移为 PAPER/PRINT_COPY，不删除 ar_boxing 留痕。
-- =============================================================================

CREATE TABLE op_archive_carrier (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  archive_id BIGINT NOT NULL,
  carrier_type varchar(16) NOT NULL,
  carrier_role varchar(24) NOT NULL,
  box_id BIGINT DEFAULT NULL,
  storage_system varchar(128) DEFAULT NULL,
  storage_path varchar(512) DEFAULT NULL,
  backup_media_no varchar(128) DEFAULT NULL,
  backup_cycle varchar(64) DEFAULT NULL,
  linked_carrier_id BIGINT DEFAULT NULL,
  status varchar(24) DEFAULT 'ACTIVE' NOT NULL,
  remark varchar(500) DEFAULT NULL,
  create_by BIGINT DEFAULT NULL,
  create_time datetime DEFAULT CURRENT_TIMESTAMP,
  update_time datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);

CREATE UNIQUE INDEX uk_op_archive_carrier_role
  ON op_archive_carrier (tenant_id, archive_id, carrier_type, carrier_role);

CREATE INDEX idx_op_archive_carrier_archive
  ON op_archive_carrier (tenant_id, archive_id);

CREATE INDEX idx_op_archive_carrier_box
  ON op_archive_carrier (tenant_id, box_id);

-- 1. 纸质卷：回填 PAPER / ORIGINAL（盒位取卷级镜像）
INSERT INTO op_archive_carrier
  (tenant_id, archive_id, carrier_type, carrier_role, box_id, status, create_time, update_time)
SELECT a.tenant_id, a.id, 'PAPER', 'ORIGINAL', a.box_id, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
  FROM op_archive a
 WHERE a.del_flag = 0
   AND a.carrier_type = 'PAPER'
   AND NOT EXISTS (
     SELECT 1 FROM op_archive_carrier c
      WHERE c.tenant_id = a.tenant_id
        AND c.archive_id = a.id
        AND c.carrier_type = 'PAPER'
        AND c.carrier_role = 'ORIGINAL');

-- 2. 电子卷：回填 ELECTRONIC / ORIGINAL
INSERT INTO op_archive_carrier
  (tenant_id, archive_id, carrier_type, carrier_role, storage_system, status, create_time, update_time)
SELECT a.tenant_id, a.id, 'ELECTRONIC', 'ORIGINAL', '本系统电子档案库', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
  FROM op_archive a
 WHERE a.del_flag = 0
   AND a.carrier_type = 'ELECTRONIC'
   AND NOT EXISTS (
     SELECT 1 FROM op_archive_carrier c
      WHERE c.tenant_id = a.tenant_id
        AND c.archive_id = a.id
        AND c.carrier_type = 'ELECTRONIC'
        AND c.carrier_role = 'ORIGINAL');

-- 3. 历史“电子卷 + 装盒”数据：迁移为纸质副本载体件
INSERT INTO op_archive_carrier
  (tenant_id, archive_id, carrier_type, carrier_role, box_id, status, remark, create_time, update_time)
SELECT a.tenant_id, a.id, 'PAPER', 'PRINT_COPY', a.box_id, 'ACTIVE',
       '历史装盒记录迁移：请核实是否存在纸质副本，不存在可撤销',
       CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
  FROM op_archive a
 WHERE a.del_flag = 0
   AND a.carrier_type = 'ELECTRONIC'
   AND a.box_id IS NOT NULL
   AND NOT EXISTS (
     SELECT 1 FROM op_archive_carrier c
      WHERE c.tenant_id = a.tenant_id
        AND c.archive_id = a.id
        AND c.carrier_type = 'PAPER'
        AND c.carrier_role = 'PRINT_COPY');

-- 回填副本与电子原件的关联
UPDATE op_archive_carrier pc
   SET linked_carrier_id = (
     SELECT oc.id FROM op_archive_carrier oc
      WHERE oc.tenant_id = pc.tenant_id
        AND oc.archive_id = pc.archive_id
        AND oc.carrier_type = 'ELECTRONIC'
        AND oc.carrier_role = 'ORIGINAL')
 WHERE pc.carrier_type = 'PAPER'
   AND pc.carrier_role = 'PRINT_COPY'
   AND pc.linked_carrier_id IS NULL
   AND EXISTS (
     SELECT 1 FROM op_archive_carrier oc
      WHERE oc.tenant_id = pc.tenant_id
        AND oc.archive_id = pc.archive_id
        AND oc.carrier_type = 'ELECTRONIC'
        AND oc.carrier_role = 'ORIGINAL');

UPDATE op_archive
   SET box_id = NULL
 WHERE del_flag = 0
   AND carrier_type = 'ELECTRONIC'
   AND box_id IS NOT NULL;
