-- =============================================================================
-- V1.1.0  档案生命周期融合迁移（27 项需求 + 外部推送通道）
--
-- 设计文档：docs/归档生命周期融合设计.md
-- 前置：V1.0.0_archive_baseline.sql 已执行
--
-- 幂等策略：MySQL 8.0 不支持 ADD COLUMN IF NOT EXISTS，统一用 information_schema
-- 判断后由 information_schema 动态生成 DDL 执行；重复执行不会报错。
-- 本文件可直接多次执行。
--
-- 明确排除：扫描发票 / 扫描档案 / 整理抵扣发票联（用户裁定不做）
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 0. 幂等 DDL 辅助过程（执行完 DROP，不留库）
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS `_archive_add_column`;
DELIMITER $$
CREATE PROCEDURE `_archive_add_column`(
  IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_ddl TEXT
)
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_column
  ) THEN
    SET @sql = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_column, '` ', p_ddl);
    PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
  END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 1. op_archive 扩展（生命周期轴 + 政策轴 + 分册/库位/交接关联）
-- -----------------------------------------------------------------------------
CALL `_archive_add_column`('op_archive', 'lifecycle_stage',
  "VARCHAR(24) NOT NULL DEFAULT 'SUBMITTED' COMMENT '生命周期阶段:SUBMITTED/SORTED/ARCHIVING/SHELVED/IN_USE/DISPOSING/DISPOSED' AFTER archive_status");
CALL `_archive_add_column`('op_archive', 'policy_mode',
  "VARCHAR(24) DEFAULT NULL COMMENT '归档政策模式:LEGACY_PAPER(2014前)/ELECTRONIC_ONLY(仅电子)/DUAL/PAPER' AFTER lifecycle_stage");
CALL `_archive_add_column`('op_archive', 'fascicle_count',
  "INT NOT NULL DEFAULT 0 COMMENT '分册数' AFTER policy_mode");
CALL `_archive_add_column`('op_archive', 'shelved_at',
  "DATETIME DEFAULT NULL COMMENT '实物入柜时间' AFTER fascicle_count");
CALL `_archive_add_column`('op_archive', 'last_handover_id',
  "BIGINT DEFAULT NULL COMMENT '最近一次实物交接单ID' AFTER shelved_at");

-- 存量卷：按 archive_status 回填生命周期阶段（只填默认值 SUBMITTED 的行）
UPDATE `op_archive`
   SET `lifecycle_stage` = CASE `archive_status`
        WHEN 'ARCHIVED' THEN 'SHELVED'
        WHEN 'DISPOSED' THEN 'DISPOSED'
        WHEN 'ARCHIVING' THEN 'ARCHIVING'
        ELSE 'SUBMITTED' END
 WHERE `lifecycle_stage` = 'SUBMITTED'
   AND (`archive_status` <> 'PENDING' OR `archive_status` IS NULL);

ALTER TABLE `op_archive`
  ADD KEY `idx_tenant_lifecycle` (`tenant_id`,`lifecycle_stage`,`del_flag`),
  ADD KEY `idx_tenant_policy` (`tenant_id`,`policy_mode`);

-- -----------------------------------------------------------------------------
-- 2. op_archive_item 扩展（件归属分册）
-- -----------------------------------------------------------------------------
CALL `_archive_add_column`('op_archive_item', 'fascicle_id',
  "BIGINT DEFAULT NULL COMMENT '所属分册ID(ar_fascicle.id)' AFTER archive_id");
ALTER TABLE `op_archive_item` ADD KEY `idx_tenant_fascicle` (`tenant_id`,`fascicle_id`);

-- -----------------------------------------------------------------------------
-- 3. archive_access_log 扩展（介质 + 交接单关联）
-- -----------------------------------------------------------------------------
CALL `_archive_add_column`('archive_access_log', 'access_medium',
  "VARCHAR(16) NOT NULL DEFAULT 'ELECTRONIC' COMMENT '查阅介质:ELECTRONIC电子/PHYSICAL实物' AFTER access_type");
CALL `_archive_add_column`('archive_access_log', 'handover_id',
  "BIGINT DEFAULT NULL COMMENT '实物交接单ID(ar_handover.id)' AFTER access_medium");

-- -----------------------------------------------------------------------------
-- 4. ar_submission 统一提交单（FM1-1~FM1-6 + 外部推送六源归一）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_submission` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `submission_no` VARCHAR(64) NOT NULL COMMENT '提交单号',
  `source_type` VARCHAR(32) NOT NULL COMMENT '来源:FM1_1报账单/FM1_2 AP发票/FM1_3手工凭证/FM1_4非凭证单据/FM1_5合同/FM1_6 AP付款单/INBOUND外部推送',
  `external_key` VARCHAR(128) DEFAULT NULL COMMENT '外部系统业务幂等键(source_type+external_key唯一)',
  `channel_code` VARCHAR(64) DEFAULT NULL COMMENT '外部推送通道编码',
  `biz_type` VARCHAR(32) DEFAULT NULL COMMENT '业务类型',
  `biz_id` BIGINT DEFAULT NULL COMMENT '业务主键',
  `biz_no` VARCHAR(128) DEFAULT NULL COMMENT '业务单号',
  `title` VARCHAR(300) DEFAULT NULL COMMENT '标题',
  `archive_year` INT DEFAULT NULL COMMENT '档案年度',
  `retention_years` INT DEFAULT NULL COMMENT '保管年限',
  `carrier_type` VARCHAR(16) NOT NULL DEFAULT 'PAPER' COMMENT '载体:PAPER/ELECTRONIC',
  `file_manifest` JSON DEFAULT NULL COMMENT '文件清单(JSON数组:fileId/name/hash/size)',
  `policy_mode` VARCHAR(24) DEFAULT NULL COMMENT '政策判定结果(ArchivePolicyService写入)',
  `policy_checked_at` DATETIME DEFAULT NULL,
  `status` VARCHAR(24) NOT NULL DEFAULT 'RECEIVED' COMMENT 'RECEIVED/CHECKED/CONVERTED/RETURNED/REJECTED',
  `lifecycle_stage` VARCHAR(24) DEFAULT NULL COMMENT '转成档案后回写的生命周期阶段',
  `archive_id` BIGINT DEFAULT NULL COMMENT '转换生成的档案卷ID',
  `return_reason` VARCHAR(500) DEFAULT NULL COMMENT 'FM3-1退回原因',
  `returned_at` DATETIME DEFAULT NULL,
  `returned_by` BIGINT DEFAULT NULL,
  `submitter_id` BIGINT DEFAULT NULL COMMENT '提交人',
  `submitted_at` DATETIME DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_sub_no` (`tenant_id`,`submission_no`),
  UNIQUE KEY `uk_tenant_src_ext` (`tenant_id`,`source_type`,`external_key`),
  KEY `idx_tenant_status` (`tenant_id`,`status`,`del_flag`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='统一提交单(FM1-1~FM1-6+外部推送)';

-- -----------------------------------------------------------------------------
-- 5. ar_inbound_channel 外部推送通道（密钥只存 hash）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_inbound_channel` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL COMMENT '通道归属租户(tenantId由此决定,不信请求头)',
  `channel_code` VARCHAR(64) NOT NULL COMMENT '通道编码',
  `channel_name` VARCHAR(200) DEFAULT NULL,
  `secret_hash` VARCHAR(128) NOT NULL COMMENT '密钥SHA-256(首次下发明文后不可回读)',
  `allowed_source_types` VARCHAR(500) DEFAULT NULL COMMENT '允许的source_type逗号串,空=不限',
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `max_skew_seconds` INT NOT NULL DEFAULT 300,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_channel` (`tenant_id`,`channel_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='外部系统推送通道';

-- -----------------------------------------------------------------------------
-- 6. ar_fascicle 分册（档案分册 + 发票分册统一）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_fascicle` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `archive_id` BIGINT NOT NULL COMMENT '所属档案卷',
  `fascicle_no` VARCHAR(64) NOT NULL COMMENT '分册号(租户内唯一)',
  `fascicle_type` VARCHAR(24) NOT NULL DEFAULT 'ARCHIVE' COMMENT 'ARCHIVE档案分册/INVOICE发票分册',
  `seq_no` INT NOT NULL DEFAULT 1 COMMENT '册序号',
  `item_count` INT NOT NULL DEFAULT 0 COMMENT '册内件数',
  `page_from` INT DEFAULT NULL COMMENT '起页',
  `page_to` INT DEFAULT NULL COMMENT '止页',
  `total_pages` INT DEFAULT NULL,
  `cover_printed_at` DATETIME DEFAULT NULL COMMENT '封面打印时间',
  `list_printed_at` DATETIME DEFAULT NULL COMMENT '清单打印时间',
  `sealed` TINYINT NOT NULL DEFAULT 0 COMMENT '是否已装订封册',
  `remark` VARCHAR(500) DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_fascicle_no` (`tenant_id`,`fascicle_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案分册';

-- -----------------------------------------------------------------------------
-- 7. ar_handover 实物交接（借阅/归还/转移统一台账）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_handover` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `handover_no` VARCHAR(64) NOT NULL COMMENT '交接单号',
  `archive_id` BIGINT NOT NULL,
  `access_log_id` BIGINT DEFAULT NULL COMMENT '关联调阅申请',
  `action` VARCHAR(16) NOT NULL COMMENT 'BORROW借出/RETURN归还/TRANSFER转移',
  `box_id` BIGINT DEFAULT NULL COMMENT '涉及档案盒',
  `shelf_code` VARCHAR(64) DEFAULT NULL COMMENT '交接时货架号快照',
  `from_party` VARCHAR(200) DEFAULT NULL COMMENT '交出方(部门/公司)',
  `to_party` VARCHAR(200) DEFAULT NULL COMMENT '接收方',
  `custodian_id` BIGINT DEFAULT NULL COMMENT '保管人(借出时=领用人,归还时=接收档案员)',
  `item_list` JSON DEFAULT NULL COMMENT '交接件清单',
  `due_at` DATETIME DEFAULT NULL COMMENT '应还时间',
  `actual_at` DATETIME DEFAULT NULL COMMENT '实际交接时间',
  `condition_check` VARCHAR(32) DEFAULT NULL COMMENT '归还状况:INTACT完好/DAMAGED破损/MISSING缺失',
  `receipt_file_id` BIGINT DEFAULT NULL COMMENT '交接回执文件ID',
  `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/COMPLETED/OVERDUE/CANCELLED',
  `operator_id` BIGINT DEFAULT NULL COMMENT '经办人',
  `remark` VARCHAR(500) DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_handover_no` (`tenant_id`,`handover_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_due` (`tenant_id`,`status`,`due_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='实物档案交接台账(借阅/归还/转移)';

-- -----------------------------------------------------------------------------
-- 8. ar_boxing 装箱入柜动作留痕
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_boxing` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `archive_id` BIGINT NOT NULL,
  `box_id` BIGINT DEFAULT NULL,
  `action` VARCHAR(16) NOT NULL COMMENT 'BIND装盒/UNBIND出盒/SEAL封盒/SHELF入柜',
  `shelf_code` VARCHAR(64) DEFAULT NULL,
  `from_box_id` BIGINT DEFAULT NULL,
  `operator_id` BIGINT DEFAULT NULL,
  `acted_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `remark` VARCHAR(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_box` (`tenant_id`,`box_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案装箱入柜动作台账';

-- -----------------------------------------------------------------------------
-- 9. ar_print_job 打印留痕（封面/凭证/分册清单/发票清单统一）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_print_job` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `print_no` VARCHAR(64) NOT NULL COMMENT '打印批次号',
  `print_type` VARCHAR(32) NOT NULL COMMENT 'BILL_COVER报账单封面/VOUCHER凭证/ARCHIVE_COVER归档封面/FASCICLE_LIST分册清单/INVOICE_LIST发票清单',
  `archive_id` BIGINT NOT NULL,
  `fascicle_id` BIGINT DEFAULT NULL,
  `submission_id` BIGINT DEFAULT NULL,
  `template_code` VARCHAR(64) DEFAULT NULL,
  `copies` INT NOT NULL DEFAULT 1,
  `content_json` JSON DEFAULT NULL COMMENT '套打数据快照',
  `printed_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `operator_id` BIGINT DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_print_no` (`tenant_id`,`print_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_type` (`tenant_id`,`print_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案打印留痕';

-- -----------------------------------------------------------------------------
-- 10. ar_policy_check 79号令政策判定留痕
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_policy_check` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `archive_id` BIGINT DEFAULT NULL,
  `submission_id` BIGINT DEFAULT NULL,
  `rule_code` VARCHAR(64) NOT NULL COMMENT 'PRE_2014/FULL_YEAR/ELECTRONIC_ART8/ELECTRONIC_ART9',
  `matched` TINYINT NOT NULL DEFAULT 0,
  `evidence_json` JSON DEFAULT NULL COMMENT '判定依据(年度/条件命中/原文条款)',
  `check_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_sub` (`tenant_id`,`submission_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='79号令政策判定留痕';

-- -----------------------------------------------------------------------------
-- 11. ar_destroy_supervision 销毁监销回执（FM5-1 实物销毁闭环）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ar_destroy_supervision` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tenant_id` BIGINT NOT NULL,
  `destroy_id` BIGINT NOT NULL COMMENT 'archive_destroy_approval.id',
  `supervisor_ids` JSON NOT NULL COMMENT '监销人ID列表',
  `supervision_opinion` VARCHAR(500) DEFAULT NULL,
  `destroy_method` VARCHAR(64) DEFAULT NULL COMMENT '销毁方式:SHRED焚烧/PULP化浆/ERASE擦除',
  `destroy_location` VARCHAR(200) DEFAULT NULL,
  `planned_count` INT DEFAULT NULL COMMENT '应销毁件数',
  `actual_count` INT DEFAULT NULL COMMENT '实销件数',
  `receipt_no` VARCHAR(64) DEFAULT NULL COMMENT '销毁回执号',
  `receipt_file_id` BIGINT DEFAULT NULL COMMENT '回执扫描件/电子件文件ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `del_flag` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_destroy` (`tenant_id`,`destroy_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='销毁监销回执';

-- -----------------------------------------------------------------------------
-- 12. 归档规则表补 AP 发票档案类型
-- -----------------------------------------------------------------------------
INSERT INTO `ar_archive_rule`
  (`tenant_id`,`biz_type`,`rule_name`,`retention_years`,`group_rule`,`numbering_rule`,`enabled`,`effective_from`,`remark`,`create_time`)
SELECT 1, 'INVOICE', 'AP发票(含发货单)', 30, 'PER_MONTH', 'FP-{YEAR}-{MONTH}-{SEQ}', 1, NULL,
       'PPT档案类型:AP发票（含以对方为准的发货单）；原始凭证30年', NOW()
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM (SELECT * FROM `ar_archive_rule`) r
  WHERE r.tenant_id = 1 AND r.biz_type = 'INVOICE'
);

-- -----------------------------------------------------------------------------
-- 13. 清理辅助过程
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS `_archive_add_column`;
