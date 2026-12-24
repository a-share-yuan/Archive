-- =============================================================================
-- 电子会计档案管理系统 —— MySQL 8 全量建库与增量脚本（合并版）
-- =============================================================================
-- 本文件由 sql/ 下分版本脚本按版本号升序合并而成，可直接一次性执行。
-- 每段以 "-- >>> BEGIN SOURCE: <原文件名>" 标记，便于追溯与逐段校验。
-- 执行：mysql -u root -p --default-character-set=utf8mb4 fssc_archive < sql/V1.0.0_archive_full.sql
-- 幂等：各段沿用 CREATE TABLE IF NOT EXISTS / 列存在检查 / WHERE NOT EXISTS 等幂等写法。
-- =============================================================================

-- >>> BEGIN SOURCE: V1.0.0_archive_baseline.sql
-- =============================================================================
-- 会计档案管理系统 —— 独立库建表脚本（MySQL 8）
--
-- 库名：fssc_archive
--
-- 与 FSSC 主库的关系：
--   · 本库<b>只存档案域数据</b>（案卷/卷内件/调阅/销毁/附件/库位/规则/取证包）
--   · 会计数据（凭证/单据/用户/文件）<b>不复制过来</b>，一律经契约层实时取
--   · 迁移来源：FSSC 主库的 op_archive / op_archive_item / archive_access_log /
--              archive_attachment / archive_destroy_approval 五张表
--   · 新增：ar_shelf / ar_archive_box / ar_archive_rule / ar_evidence_package
--     + op_archive.box_id / op_archive.scheme_no 两列
--
-- 执行顺序：00 → 01 → 02
-- 回滚：   02 → 01 → 00
-- =============================================================================

CREATE DATABASE IF NOT EXISTS `fssc_archive`
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE `fssc_archive`;

-- =============================================================================
-- V1.0.0  档案域核心表（从 FSSC 主库迁移）
-- =============================================================================

-- 案卷主表
CREATE TABLE IF NOT EXISTS `op_archive` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_no` varchar(64) NOT NULL COMMENT '档案编号',
  `archive_code` varchar(64) DEFAULT NULL COMMENT '档案编码(冗余)',
  `archive_type` varchar(20) NOT NULL DEFAULT 'BILL' COMMENT '档案类型:BILL单据/VOUCHER凭证/CONTRACT合同/REPORT报表/OTHER',
  `carrier_type` varchar(16) NOT NULL DEFAULT 'PAPER' COMMENT '载体类型：PAPER 纸质（原件保管，归档前必须逐件编页）/ ELECTRONIC 电子（按件计数，不强制编页）',
  `archive_year` int DEFAULT NULL COMMENT '档案年度',
  `archive_period` varchar(20) DEFAULT NULL COMMENT '档案期间(YYYY-MM)',
  `ref_id` bigint NOT NULL COMMENT '关联主键(单据ID/凭证ID)',
  `bill_id` bigint DEFAULT NULL COMMENT '来源单据ID',
  `voucher_id` bigint DEFAULT NULL COMMENT '来源凭证ID【凭证穿透的关键列】',
  `related_ids` varchar(1000) DEFAULT NULL COMMENT '关联ID列表JSON',
  `ref_no` varchar(64) DEFAULT NULL COMMENT '关联单号',
  `title` varchar(300) DEFAULT NULL COMMENT '档案标题',
  `company_id` bigint DEFAULT NULL COMMENT '所属公司',
  `period_year` int DEFAULT NULL COMMENT '会计年度',
  `period_month` int DEFAULT NULL COMMENT '会计月份',
  `file_id` bigint DEFAULT NULL COMMENT '归档文件ID(sys_file)',
  `filing_user_id` bigint DEFAULT NULL COMMENT '归档人',
  `filing_time` datetime DEFAULT NULL COMMENT '归档时间',
  `retention_years` int DEFAULT '10' COMMENT '保管年限',
  `destroy_date` date DEFAULT NULL COMMENT '到期销毁日期',
  `integrity_hash` varchar(64) DEFAULT NULL COMMENT '完整性哈希',
  `integrity_status` varchar(20) DEFAULT 'UNKNOWN' COMMENT '完整性状态:VERIFIED/MISMATCH/UNKNOWN',
  `archive_status` varchar(20) DEFAULT 'PENDING' COMMENT '归档状态(流程轴):PENDING/ARCHIVING/ARCHIVED/DISPOSED',
  `archived_at` datetime DEFAULT NULL COMMENT '归档时间',
  `destroyed_at` datetime DEFAULT NULL COMMENT '销毁时间',
  `status` varchar(20) NOT NULL DEFAULT 'FILED' COMMENT '保管处置状态:FILED已归档/EXPIRED到期/DESTROYED已销毁',
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  `proc_inst_id` varchar(64) DEFAULT NULL COMMENT 'source wf process instance id',
  `paper_keeper_company_id` bigint DEFAULT NULL COMMENT '原件保管单位；非集中模式必填，集中模式为空',
  `paper_location` varchar(200) DEFAULT NULL COMMENT '原件存放位置（非集中模式的原单位库房/柜位）',
  `box_id` bigint DEFAULT NULL COMMENT '所属档案盒ID（独立档案系统新增，取件链路：卷→盒→库位）',
  `scheme_no` varchar(64) DEFAULT NULL COMMENT '归档方案编号（独立档案系统新增，落行便于核对归档标准）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_archive_no` (`tenant_id`,`archive_no`),
  KEY `idx_tenant` (`tenant_id`),
  KEY `idx_tenant_ref` (`tenant_id`,`archive_type`,`ref_id`),
  KEY `idx_proc_inst_id` (`proc_inst_id`),
  KEY `idx_tenant_owner` (`tenant_id`,`filing_user_id`),
  KEY `idx_tenant_bill` (`tenant_id`,`bill_id`,`archive_type`),
  KEY `idx_t_del_comp_ct` (`tenant_id`,`del_flag`,`company_id`,`create_time`),
  KEY `idx_t_del_comp_status` (`tenant_id`,`del_flag`,`company_id`,`archive_status`,`archived_at`),
  KEY `idx_t_del_comp_status_ct` (`tenant_id`,`del_flag`,`company_id`,`archive_status`,`create_time`),
  KEY `idx_t_del_status` (`tenant_id`,`del_flag`,`archive_status`),
  -- ★ 凭证穿透的关键索引：原 FSSC 主库【没有】任何含 voucher_id 的索引，
  --   导致 WHERE voucher_id = ? 必然整表扫（op_archive 65 万行/份）。
  --   凭证是档案系统唯一查找入口，这个索引是穿透能力的性能底线。
  KEY `idx_tenant_voucher` (`tenant_id`,`voucher_id`,`del_flag`),
  -- 按凭证号反查（历史卷 voucher_id 可能为空，只有 ref_no）
  KEY `idx_tenant_ref_no` (`tenant_id`,`ref_no`),
  -- 盒 → 库位链路
  KEY `idx_tenant_box` (`tenant_id`,`box_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案案卷主表';

-- 案卷卷内件清单（一卷多件，DA/T 22—2015 以"件"为最小整理单位）
CREATE TABLE IF NOT EXISTS `op_archive_item` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `archive_id` bigint NOT NULL COMMENT '所属案卷 op_archive.id',
  `seq_no` int NOT NULL COMMENT '卷内件号，自 1 连续（DA/T 22 件号）',
  `bill_type` varchar(32) DEFAULT NULL COMMENT '来源单据类型',
  `bill_id` bigint DEFAULT NULL COMMENT '来源单据主键',
  `bill_no` varchar(64) DEFAULT NULL COMMENT '来源单据编号（冗余，供卷内目录直显）',
  `voucher_no` varchar(64) DEFAULT NULL COMMENT '来源凭证号（冗余）【凭证穿透的备用检索键】',
  `item_date` date DEFAULT NULL COMMENT '件日期（业务日期/凭证日期）',
  `title` varchar(200) DEFAULT NULL COMMENT '件题名（默认取单据标题）',
  `page_from` int DEFAULT NULL COMMENT '起页（P1 编页；纸质卷必填）',
  `page_count` int DEFAULT NULL COMMENT '页数（P1；电子卷以文件数替代）',
  `file_ids` varchar(1000) DEFAULT NULL COMMENT '该件的文件ID清单，逗号串，顺序即卷内文件顺序',
  `content_hash` varchar(64) DEFAULT NULL COMMENT '件级快照哈希',
  `amount` decimal(18,2) DEFAULT NULL COMMENT '件金额（卷合计与审批核对用）',
  `company_id` bigint DEFAULT NULL COMMENT '件所属公司；禁止跨公司混卷',
  `remark` varchar(500) DEFAULT NULL,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_arc_item_seq` (`tenant_id`,`archive_id`,`seq_no`),
  KEY `idx_arc_item_bill` (`tenant_id`,`bill_id`,`del_flag`),
  KEY `idx_arc_item_archive` (`archive_id`,`del_flag`),
  -- ★ 凭证号索引（原库缺失）
  KEY `idx_arc_item_voucher` (`tenant_id`,`voucher_no`,`del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='案卷卷内件清单（一卷多件）';

-- 调阅记录（借阅申请与审批）
CREATE TABLE IF NOT EXISTS `archive_access_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `access_no` varchar(32) DEFAULT NULL COMMENT '调阅申请单号（JY+yyyyMMdd+流水）',
  `tenant_id` bigint DEFAULT NULL COMMENT '租户ID',
  `archive_id` bigint NOT NULL COMMENT '档案ID',
  `access_type` varchar(16) NOT NULL COMMENT '访问类型：VIEW/DOWNLOAD/PRINT',
  `access_reason` varchar(256) NOT NULL COMMENT '调阅原因',
  `requester_id` bigint NOT NULL COMMENT '申请人ID',
  `approver_id` bigint DEFAULT NULL COMMENT '审批人ID',
  `approval_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '审批状态：PENDING/APPROVED/REJECTED',
  `approved_at` datetime DEFAULT NULL COMMENT '审批时间',
  `accessed_at` datetime DEFAULT NULL COMMENT '实际调阅时间',
  `ip_address` varchar(64) DEFAULT NULL COMMENT 'IP地址',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_archive_access_no` (`access_no`),
  KEY `idx_archive_id` (`archive_id`),
  KEY `idx_requester_id` (`requester_id`),
  KEY `idx_approval_status` (`approval_status`),
  KEY `idx_created_at` (`created_at`),
  KEY `idx_tal_tenant_status_ct` (`tenant_id`,`approval_status`,`created_at`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案调阅记录表';

-- 档案附件
CREATE TABLE IF NOT EXISTS `archive_attachment` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `tenant_id` bigint DEFAULT NULL COMMENT '租户ID',
  `archive_id` bigint NOT NULL COMMENT '档案ID',
  `file_type` varchar(32) NOT NULL COMMENT '文件类型：PDF/IMAGE/DOC',
  `file_name` varchar(256) NOT NULL COMMENT '文件名',
  `file_url` varchar(512) NOT NULL COMMENT '存储路径',
  `file_size` bigint NOT NULL COMMENT '文件大小（字节）',
  `content_hash` varchar(128) NOT NULL COMMENT '内容哈希（SHA-256）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_archive_id` (`archive_id`),
  KEY `idx_file_type` (`file_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案附件表';

-- 销毁审批（双人复核双签）
CREATE TABLE IF NOT EXISTS `archive_destroy_approval` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `tenant_id` bigint DEFAULT NULL COMMENT '租户ID',
  `destroy_code` varchar(64) NOT NULL COMMENT '销毁批次号',
  `archive_ids` text NOT NULL COMMENT '待销毁档案ID列表（JSON）',
  `destroy_reason` varchar(256) NOT NULL COMMENT '销毁原因',
  `applicant_id` bigint NOT NULL COMMENT '申请人ID',
  `approver_id` bigint DEFAULT NULL COMMENT '审批人ID（双签第一人）',
  `second_approver_id` bigint DEFAULT NULL COMMENT '第二审批人（双人审批）',
  `approval_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '审批状态：PENDING待签/APPROVED双签完成/REJECTED已否决',
  `approved_at` datetime DEFAULT NULL COMMENT '审批通过时间',
  `second_approved_at` datetime DEFAULT NULL COMMENT '第二复核通过时间',
  `destroyed_at` datetime DEFAULT NULL COMMENT '实际销毁时间',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_destroy_code` (`destroy_code`),
  KEY `idx_approval_status` (`approval_status`),
  KEY `idx_applicant_id` (`applicant_id`),
  KEY `idx_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案销毁审批表';

-- =============================================================================
-- V1.0.1  独立档案系统新增表
-- =============================================================================

-- 库位 / 货架（取件定位的终点）
CREATE TABLE IF NOT EXISTS `ar_shelf` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `shelf_code` varchar(64) NOT NULL COMMENT '库位编号（货架号），租户内唯一，如 A-03-02-15',
  `area_name` varchar(100) DEFAULT NULL COMMENT '库房/区域名称',
  `row_no` int DEFAULT NULL COMMENT '排',
  `col_no` int DEFAULT NULL COMMENT '列',
  `layer_no` int DEFAULT NULL COMMENT '层',
  `capacity` int DEFAULT NULL COMMENT '容量（可放档案盒数）',
  `used_count` int DEFAULT '0' COMMENT '已占用盒数',
  `status` varchar(16) NOT NULL DEFAULT 'NORMAL' COMMENT '状态：NORMAL正常/DISABLED停用',
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_shelf_code` (`tenant_id`,`shelf_code`),
  KEY `idx_tenant_area` (`tenant_id`,`area_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案库位/货架表';

-- 档案盒（一盒多卷）
CREATE TABLE IF NOT EXISTS `ar_archive_box` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `box_no` varchar(64) NOT NULL COMMENT '盒号，租户内唯一',
  `archive_year` int DEFAULT NULL COMMENT '所属档案年度',
  `archive_type` varchar(20) DEFAULT NULL COMMENT '档案类型',
  `scheme_no` varchar(64) DEFAULT NULL COMMENT '归档方案编号',
  `shelf_id` bigint DEFAULT NULL COMMENT '所属库位ID（指向 ar_shelf.id）',
  `shelf_code` varchar(64) DEFAULT NULL COMMENT '冗余货架号（免联表直显）',
  `volume_count` int DEFAULT '0' COMMENT '卷数',
  `status` varchar(16) NOT NULL DEFAULT 'OPEN' COMMENT '状态：SEALED已封盒/OPEN在用/DESTROYED已销毁',
  `sealed_at` datetime DEFAULT NULL COMMENT '封盒时间',
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_box_no` (`tenant_id`,`box_no`),
  KEY `idx_tenant_shelf` (`tenant_id`,`shelf_id`),
  KEY `idx_tenant_year_type` (`tenant_id`,`archive_year`,`archive_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案盒表';

-- 归档规则（可配置归档标准，参考蒙牛）
CREATE TABLE IF NOT EXISTS `ar_archive_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `biz_type` varchar(32) NOT NULL COMMENT '业务类型（BILL/VOUCHER/CONTRACT/REPORT/ALL）',
  `rule_name` varchar(100) DEFAULT NULL COMMENT '规则名称',
  `retention_years` int NOT NULL COMMENT '保管年限（会计档案管理办法：原始凭证/账簿 30 年、月/季报 10 年）',
  `group_rule` varchar(32) DEFAULT 'PER_YEAR' COMMENT '组卷规则：PER_YEAR按年/PER_MONTH按月/PER_COMPANY按公司',
  `numbering_rule` varchar(100) DEFAULT NULL COMMENT '编号规则模板（占位符 {YEAR}{MONTH}{SEQ}）',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `effective_from` varchar(10) DEFAULT NULL COMMENT '生效起（YYYY-MM-DD）',
  `effective_to` varchar(10) DEFAULT NULL COMMENT '生效止（YYYY-MM-DD，空＝长期）',
  `remark` varchar(500) DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_biz_type` (`tenant_id`,`biz_type`,`enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='归档规则表';

-- 取证包（批量打印，零扫描）
CREATE TABLE IF NOT EXISTS `ar_evidence_package` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `package_no` varchar(64) NOT NULL COMMENT '取证包编号',
  `package_name` varchar(200) DEFAULT NULL COMMENT '取证包名称',
  `scope_json` text DEFAULT NULL COMMENT '范围条件JSON（凭证ID集合/期间/类型）',
  `item_count` int DEFAULT '0' COMMENT '件数',
  `file_count` int DEFAULT '0' COMMENT '文件总数',
  `file_path` varchar(500) DEFAULT NULL COMMENT '打包产物路径',
  `build_status` varchar(16) NOT NULL DEFAULT 'GENERATING' COMMENT '生成状态：GENERATING/READY/FAILED',
  `print_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '打印状态：PENDING/PRINTED',
  `created_by` bigint DEFAULT NULL COMMENT '生成人',
  `created_at` datetime DEFAULT NULL COMMENT '生成时间',
  `remark` varchar(500) DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_package_no` (`tenant_id`,`package_no`),
  KEY `idx_tenant_created` (`tenant_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='取证包表';

-- =============================================================================
-- 初始化数据：归档规则默认模板（参考蒙牛归档标准 + 会计档案管理办法）
-- =============================================================================
INSERT INTO `ar_archive_rule`
  (`tenant_id`,`biz_type`,`rule_name`,`retention_years`,`group_rule`,`numbering_rule`,`enabled`,`effective_from`,`remark`,`create_time`)
VALUES
  (1,'BILL','原始凭证/报销单据',30,'PER_MONTH','DA-{YEAR}-{MONTH}-{SEQ}',1,NULL,
   '《会计档案管理办法》原始凭证 30 年；按月组卷',NOW()),
  (1,'VOUCHER','会计凭证',30,'PER_MONTH','PZ-{YEAR}-{MONTH}-{SEQ}',1,NULL,
   '《会计档案管理办法》会计账簿 30 年',NOW()),
  (1,'CONTRACT','合同',30,'PER_YEAR','HT-{YEAR}-{SEQ}',1,NULL,
   '合同类档案参照 30 年',NOW()),
  (1,'REPORT','财务报表',10,'PER_YEAR','BB-{YEAR}-{SEQ}',1,NULL,
   '《会计档案管理办法》季度/半年度财务会计报告 10 年',NOW()),
  (1,'ALL','通用兜底规则',10,'PER_YEAR','DA-{YEAR}-{SEQ}',1,NULL,
   '未匹配业务类型时的兜底规则',NOW());

-- =============================================================================
-- V1.0.2  数据迁移（从 FSSC 主库执行一次，跑完可删）
-- =============================================================================
-- 用法：在 FSSC 主库上执行下面的 INSERT ... SELECT，把五张表搬到 fssc_archive。
-- 前置：已把 FSSC 主库连接串配好，或在本文件顶部用 mysql -h<源库> 方式分别执行。
--
-- INSERT INTO fssc_archive.op_archive
--   SELECT * FROM fssc.op_archive;
-- INSERT INTO fssc_archive.op_archive_item
--   SELECT * FROM fssc.op_archive_item;
-- INSERT INTO fssc_archive.archive_access_log
--   SELECT * FROM fssc.archive_access_log;
-- INSERT INTO fssc_archive.archive_attachment
--   SELECT * FROM fssc.archive_attachment;
-- INSERT INTO fssc_archive.archive_destroy_approval
--   SELECT * FROM fssc.archive_destroy_approval;
--
-- 注意：迁移后 op_archive.voucher_id 可能为空（历史卷未回填凭证ID）。
-- 需要支持凭证穿透的历史数据，用下面这条补齐（按凭证号 + 单据ID 双条件唯一命中）：
--
-- UPDATE fssc_archive.op_archive a
-- JOIN fssc.op_voucher v
--   ON v.bill_id = a.bill_id AND v.voucher_no = a.ref_no
-- SET a.voucher_id = v.id
-- WHERE a.voucher_id IS NULL AND a.bill_id IS NOT NULL;
-- <<< END SOURCE: V1.0.0_archive_baseline.sql

-- >>> BEGIN SOURCE: V1.1.0_lifecycle.sql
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
-- <<< END SOURCE: V1.1.0_lifecycle.sql

-- >>> BEGIN SOURCE: V1.2.0_rbac.sql
-- =============================================================================
-- 会计档案管理系统 —— RBAC 后台管理 / 登录 / 权限 迁移脚本
--
-- 本脚本建 RBAC 后台管理所需的表与种子，
-- 本系统只有档案门户，不含多门户业务耦合。
--
-- 表清单：
--   bcp_portal_user       → sys_user
--   sys_role / sys_menu   → 同名
--   sys_role_menu / sys_user_role → 同名
--   sys_permission 系列   → 同名
--   sys_login_log / sys_security_config / sys_operation_log / sys_password_history → 同名
--   sys_admin_group       → 同名
--
-- 幂等：全部 CREATE TABLE IF NOT EXISTS / INSERT ... SELECT WHERE NOT EXISTS。
-- =============================================================================

USE `fssc_archive`;

-- ---------------------------------------------------------------------------
-- 1. 用户表（对应 bcp_portal_user，去 portal_types/partner_id）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`               BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`         VARCHAR(64)  NOT NULL COMMENT '登录名',
  `password_hash`    VARCHAR(256) NOT NULL COMMENT 'BCrypt 加盐口令',
  `real_name`        VARCHAR(64)  COMMENT '姓名',
  `status`           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
  `tenant_id`        BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
  `data_scope`       INT          NOT NULL DEFAULT 1 COMMENT '数据范围1-5',
  `company_id`       BIGINT       COMMENT '当前纳税主体',
  `dept_id`          BIGINT       COMMENT '部门ID',
  `pwd_updated_time` DATETIME     COMMENT '最近口令更新时间（有效期基准）',
  `fail_count`       INT          NOT NULL DEFAULT 0 COMMENT '连续口令失败次数',
  `locked_until`     DATETIME     COMMENT '锁定截止时间',
  `last_login_time`  DATETIME     COMMENT '最近登录时间',
  `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT NULL,
  `del_flag`         INT          NOT NULL DEFAULT 0,
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户';

-- ---------------------------------------------------------------------------
-- 2. 角色 / 菜单 / 关系表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id`               BIGINT PRIMARY KEY AUTO_INCREMENT,
  `role_code`        VARCHAR(32)  NOT NULL COMMENT '角色编码，ADMIN=内置管理员',
  `role_name`        VARCHAR(64)  NOT NULL,
  `description`      VARCHAR(256),
  `status`           VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
  `builtin`          TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '内置角色禁删禁改编码',
  `role_type`        VARCHAR(16)  NOT NULL DEFAULT 'BUSINESS' COMMENT 'GENERIC=通用角色/BUSINESS=业务角色',
  `parent_role_code` VARCHAR(64)  DEFAULT NULL COMMENT '继承的通用角色编码',
  `org_scope`        VARCHAR(256) DEFAULT NULL COMMENT '组织范围（空=不限）',
  `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     DEFAULT NULL,
  UNIQUE KEY `uk_sys_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统角色';

CREATE TABLE IF NOT EXISTS `sys_menu` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `menu_code`   VARCHAR(64) NOT NULL COMMENT '菜单编码=前端路由 name',
  `menu_name`   VARCHAR(64) NOT NULL,
  `parent_code` VARCHAR(64) NOT NULL DEFAULT 'ROOT',
  `path`        VARCHAR(128) COMMENT '前端路由 path',
  `icon`        VARCHAR(64)  COMMENT '菜单图标（FA 4.7）',
  `sort_no`     INT NOT NULL DEFAULT 100,
  `visible`     TINYINT(1) NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_sys_menu_code` (`menu_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='菜单/权限项';

CREATE TABLE IF NOT EXISTS `sys_role_menu` (
  `id`        BIGINT PRIMARY KEY AUTO_INCREMENT,
  `role_code` VARCHAR(32) NOT NULL,
  `menu_code` VARCHAR(64) NOT NULL,
  UNIQUE KEY `uk_role_menu` (`role_code`, `menu_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-菜单授权';

CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`   VARCHAR(64) NOT NULL,
  `role_code`  VARCHAR(32) NOT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_user_role` (`username`, `role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-角色授权';

-- ---------------------------------------------------------------------------
-- 3. 权限点 / 授权表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_permission` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `perm_code`   VARCHAR(96)  NOT NULL COMMENT '权限码，如 compliance:archive:list',
  `perm_name`   VARCHAR(128) NOT NULL,
  `perm_type`   VARCHAR(16)  NOT NULL DEFAULT 'BUTTON' COMMENT 'MENU/BUTTON/API/FIELD',
  `parent_code` VARCHAR(96)  DEFAULT NULL,
  `url_pattern` VARCHAR(256) DEFAULT NULL COMMENT 'API 权限对应的 URL 模式',
  `http_method` VARCHAR(16)  DEFAULT NULL,
  `field_owner` VARCHAR(64)  DEFAULT NULL,
  `sort_no`     INT NOT NULL DEFAULT 100,
  `builtin`     TINYINT(1) NOT NULL DEFAULT 0,
  `description` VARCHAR(256) DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_sys_permission_code` (`perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='权限点目录';

CREATE TABLE IF NOT EXISTS `sys_role_permission` (
  `id`        BIGINT PRIMARY KEY AUTO_INCREMENT,
  `role_code` VARCHAR(32) NOT NULL,
  `perm_code` VARCHAR(96) NOT NULL,
  UNIQUE KEY `uk_role_perm` (`role_code`, `perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-权限授权';

CREATE TABLE IF NOT EXISTS `sys_user_permission` (
  `id`        BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`  VARCHAR(64) NOT NULL,
  `perm_code` VARCHAR(96) NOT NULL,
  `grant_type` VARCHAR(16) NOT NULL DEFAULT 'ALLOW' COMMENT 'ALLOW/DENY（DENY 恒优先）',
  UNIQUE KEY `uk_user_perm` (`username`, `perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户直授/禁用权限';

-- ---------------------------------------------------------------------------
-- 4. 审计 / 安全配置 / 口令历史
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_login_log` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`    VARCHAR(64) NOT NULL,
  `ip`          VARCHAR(64),
  `result`      VARCHAR(16) NOT NULL COMMENT 'SUCCESS/FAILURE',
  `message`     VARCHAR(256),
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX `idx_login_user` (`username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录日志（SOX C4/C6）';

CREATE TABLE IF NOT EXISTS `sys_security_config` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `config_key`  VARCHAR(64) NOT NULL,
  `config_value` VARCHAR(256) NOT NULL,
  `description` VARCHAR(256),
  UNIQUE KEY `uk_sec_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='安全策略配置（热生效）';

CREATE TABLE IF NOT EXISTS `sys_operation_log` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`    VARCHAR(64),
  `module`      VARCHAR(64),
  `oper_type`   VARCHAR(32),
  `target`      VARCHAR(128),
  `description` VARCHAR(512),
  `ip`          VARCHAR(64),
  `success`     TINYINT(1) NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX `idx_oplog_user` (`username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作审计日志';

CREATE TABLE IF NOT EXISTS `sys_password_history` (
  `id`           BIGINT PRIMARY KEY AUTO_INCREMENT,
  `username`     VARCHAR(64) NOT NULL,
  `password_hash` VARCHAR(256) NOT NULL,
  `create_time`  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX `idx_pwd_hist_user` (`username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='口令历史（N次不复用）';

CREATE TABLE IF NOT EXISTS `sys_admin_group` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `group_code`  VARCHAR(64) NOT NULL,
  `group_name`  VARCHAR(128) NOT NULL,
  `admin_level` VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
  `description` VARCHAR(256),
  `builtin`     TINYINT(1) NOT NULL DEFAULT 0,
  UNIQUE KEY `uk_admin_group_code` (`group_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员组';

CREATE TABLE IF NOT EXISTS `sys_admin_group_member` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `group_code` VARCHAR(64) NOT NULL,
  `username`   VARCHAR(64) NOT NULL,
  UNIQUE KEY `uk_admin_group_member` (`group_code`, `username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员组成员';

-- ---------------------------------------------------------------------------
-- 5. 安全配置种子（参数可热改）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.min.length','10','口令最小长度' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.min.length');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.max.length','32','口令最大长度' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.max.length');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.complexity','true','是否要求大小写+数字+符号' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.complexity');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.history.count','5','历史N次不复用' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.history.count');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.expire.days','90','口令有效期天数' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.expire.days');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.remind.days','7','到期提前提醒天数' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.remind.days');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.lock.threshold','5','连续失败锁定阈值' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.lock.threshold');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'pwd.lock.minutes','30','锁定时长分钟' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='pwd.lock.minutes');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'auth.captcha.enabled','true','登录验证码开关' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='auth.captcha.enabled');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'session.max','3','同账号最大并发会话' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='session.max');
INSERT INTO `sys_security_config` (`config_key`, `config_value`, `description`) SELECT 'session.strategy','KICK_OLD','会话超限策略KICK_OLD/REJECT_NEW' WHERE NOT EXISTS (SELECT 1 FROM `sys_security_config` WHERE `config_key`='session.strategy');

-- ---------------------------------------------------------------------------
-- 6. 内置角色 / 管理员组种子
-- ---------------------------------------------------------------------------
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`) SELECT 'ADMIN','系统管理员','内置管理员，全部权限','ACTIVE',1,'GENERIC' WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='ADMIN');
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`) SELECT 'ARCHIVE_CLERK','档案管理员','归档/库位/借阅/销毁日常操作','ACTIVE',1,'BUSINESS' WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='ARCHIVE_CLERK');
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`) SELECT 'ARCHIVE_AUDITOR','审计查询员','只读凭证穿透与取证包','ACTIVE',1,'BUSINESS' WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='ARCHIVE_AUDITOR');

INSERT INTO `sys_admin_group` (`group_code`,`group_name`,`admin_level`,`description`,`builtin`) SELECT 'SYS_ADMIN','系统管理员组','SYSTEM','系统最高管理组',1 WHERE NOT EXISTS (SELECT 1 FROM `sys_admin_group` WHERE `group_code`='SYS_ADMIN');

-- ---------------------------------------------------------------------------
-- 7. 菜单种子（档案系统路由）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'voucherTrace','凭证穿透','ROOT','/voucher/trace','fa-search',10 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='voucherTrace');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'lifecycle','生命周期工作台','ROOT','/lifecycle','fa-tasks',20 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='lifecycle');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveFiling','归档整理','ROOT','/archive/filing','fa-archive',30 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveFiling');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveLibrary','档案库','ROOT','/archive/library','fa-book',40 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveLibrary');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveAccess','借阅利用','ROOT','/archive/access','fa-exchange',50 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveAccess');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'archiveDestroy','鉴定销毁','ROOT','/archive/destroy','fa-trash',60 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveDestroy');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'shelf','库位与档案盒','ROOT','/shelf','fa-building-o',70 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='shelf');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'rule','归档规则','ROOT','/rule','fa-cog',80 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='rule');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysUser','用户管理','SYS','/sys/user','fa-users',90 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysUser');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysRole','角色管理','SYS','/sys/role','fa-user-secret',100 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysRole');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysMenu','菜单管理','SYS','/sys/menu','fa-bars',110 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysMenu');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysPermission','权限点管理','SYS','/sys/permission','fa-key',120 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysPermission');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'sysLoginLog','登录日志','SYS','/sys/login-log','fa-history',130 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='sysLoginLog');
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'SYS','系统管理','ROOT','/sys','fa-cogs',900 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='SYS');

-- ---------------------------------------------------------------------------
-- 8. 权限点种子（与 archive 现有 @RequiresPerm 权限码一致 + 后台管理）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:list','档案查看','API',10,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:create','档案归档/编辑','API',20,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:create');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:archive','档案正式归档','API',30,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:archive');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archive:destroy','档案销毁','API',40,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:destroy');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archiveaccess:list','借阅查看','API',50,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archiveaccess:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archiveaccess:request','借阅申请','API',60,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archiveaccess:request');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archiveaccess:approve','借阅审批','API',70,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archiveaccess:approve');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'compliance:archivedestroy:list','销毁鉴定查看','API',80,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archivedestroy:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:user:list','用户管理','API',200,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:user:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:role:list','角色管理','API',210,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:role:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:menu:list','菜单管理','API',220,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:menu:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:permission:list','权限点管理','API',230,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:permission:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:loginlog:list','登录日志查询','API',240,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:loginlog:list');

-- ---------------------------------------------------------------------------
-- 9. 管理员种子账号（首次登录后必须修改初始口令）
-- ---------------------------------------------------------------------------
INSERT INTO `sys_user` (`username`,`password_hash`,`real_name`,`status`,`tenant_id`,`data_scope`,`pwd_updated_time`)
SELECT 'admin','$2a$10$RDjVKnnI1HG7.H14XF/EN.4AmCeI0C.4T5htqn5viSAn/nJIZCYwu','系统管理员','ACTIVE',1,1,NOW()
WHERE NOT EXISTS (SELECT 1 FROM `sys_user` WHERE `username`='admin');

INSERT INTO `sys_user_role` (`username`,`role_code`) SELECT 'admin','ADMIN' WHERE NOT EXISTS (SELECT 1 FROM `sys_user_role` WHERE `username`='admin' AND `role_code`='ADMIN');
INSERT INTO `sys_admin_group_member` (`group_code`,`username`) SELECT 'SYS_ADMIN','admin' WHERE NOT EXISTS (SELECT 1 FROM `sys_admin_group_member` WHERE `group_code`='SYS_ADMIN' AND `username`='admin');

-- 管理员全部菜单（含系统管理）
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'ADMIN',`menu_code` FROM `sys_menu` WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`=`sys_menu`.`menu_code`);

-- 档案管理员：业务菜单
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'ARCHIVE_CLERK',m.`menu_code` FROM `sys_menu` m WHERE m.`menu_code` IN ('voucherTrace','lifecycle','archiveFiling','archiveLibrary','archiveAccess','archiveDestroy','shelf','rule') AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_code`='ARCHIVE_CLERK' AND rm.`menu_code`=m.`menu_code`);
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'ARCHIVE_CLERK',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` LIKE 'compliance:%' AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='ARCHIVE_CLERK' AND rp.`perm_code`=p.`perm_code`);

-- 审计查询员：只读菜单 + 只读权限
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'ARCHIVE_AUDITOR',m.`menu_code` FROM `sys_menu` m WHERE m.`menu_code` IN ('voucherTrace','archiveLibrary') AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_code`='ARCHIVE_AUDITOR' AND rm.`menu_code`=m.`menu_code`);
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'ARCHIVE_AUDITOR',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` IN ('compliance:archive:list','compliance:archiveaccess:list','compliance:archivedestroy:list') AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='ARCHIVE_AUDITOR' AND rp.`perm_code`=p.`perm_code`);

-- ---------------------------------------------------------------------------
-- 10. 核验输出
-- ---------------------------------------------------------------------------
SELECT 'RBAC tables' AS item, COUNT(*) AS cnt FROM information_schema.tables WHERE TABLE_SCHEMA='fssc_archive' AND TABLE_NAME LIKE 'sys_%';
SELECT 'admin user' AS item, username, status FROM sys_user WHERE username='admin';
SELECT 'roles' AS item, COUNT(*) AS cnt FROM sys_role;
SELECT 'menus' AS item, COUNT(*) AS cnt FROM sys_menu;
SELECT 'permissions' AS item, COUNT(*) AS cnt FROM sys_permission;
-- <<< END SOURCE: V1.2.0_rbac.sql

-- >>> BEGIN SOURCE: V1.3.0_submission_file.sql
-- =============================================================================
-- V1.3.0 提交单附件
-- 收集阶段的上传附件独立于正式档案卷附件，提交单转卷前可增删；
-- 转卷后仅保留查阅，不再允许修改。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `ar_submission_file` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `submission_id` BIGINT NOT NULL COMMENT '提交单ID',
  `file_name` VARCHAR(256) NOT NULL COMMENT '原始文件名',
  `stored_name` VARCHAR(128) NOT NULL COMMENT '存储文件名（随机的单段文件名）',
  `file_size` BIGINT DEFAULT NULL COMMENT '文件大小（字节）',
  `content_hash` VARCHAR(64) DEFAULT NULL COMMENT '内容哈希（SHA-256）',
  `created_by` BIGINT DEFAULT NULL COMMENT '上传人',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `del_flag` TINYINT NOT NULL DEFAULT 0 COMMENT '删除标记',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_submission` (`tenant_id`, `submission_id`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='提交单附件';
-- <<< END SOURCE: V1.3.0_submission_file.sql

-- >>> BEGIN SOURCE: V1.4.0_backfill.sql
-- =============================================================================
-- V1.4.0 历史卷回填（可重复执行 / 幂等）
--
-- 两件事：
--   A) voucher_id 回填 —— 让历史卷也能走「凭证穿透」入口。
--   B) paper_location 纸质位置补录 —— 从 卷→盒→货架 链路拼六段位置。
--
-- 设计原则：
--   1) 只补 NULL，不覆盖已有值（重复执行无副作用）；
--   2) 跨库部分（fssc.op_voucher）用条件注释包裹，会计库不可用时整段跳过不报错；
--   3) 每条 UPDATE 带明确 WHERE，禁止全表无条件写。
-- =============================================================================

USE fssc_archive;

-- -----------------------------------------------------------------------------
-- A1) voucher_id 回填：会计主库可访问时，按 单据ID + 凭证号 双条件唯一命中。
--     这是生产环境的权威回填口径（凭证 ID 是会计系统主键，档案库不自建号段）。
--     演示环境 fssc 库不存在，本段是注释，不会被 MySQL 执行。
--
-- UPDATE fssc_archive.op_archive a
-- JOIN fssc.op_voucher v
--   ON v.bill_id = a.bill_id AND v.voucher_no = a.ref_no
-- SET a.voucher_id = v.id, a.update_time = NOW()
-- WHERE a.voucher_id IS NULL
--   AND a.bill_id IS NOT NULL
--   AND a.ref_no IS NOT NULL AND a.ref_no <> ''
--   AND a.del_flag = 0;
-- -----------------------------------------------------------------------------

-- -----------------------------------------------------------------------------
-- A2) voucher_id 回填：卷内件凭证号反查（档案库内可独立完成）。
--     安全口径：只有当该卷存在卷内件 voucher_no，且 voucher_no 是纯数字，
--     且恰好等于本卷 ref_no 时，才据该数字回填 voucher_id。
--     ★ 不能只凭 ref_no 是数字就回填 —— ref_no 语义是"关联单号"，把单号当凭证 ID
--       会让凭证穿透查到错误凭证（比查不到更糟）。
-- -----------------------------------------------------------------------------
UPDATE op_archive a
SET a.voucher_id = CAST(a.ref_no AS UNSIGNED),
    a.update_time = NOW()
WHERE a.voucher_id IS NULL
  AND a.del_flag = 0
  AND a.ref_no REGEXP '^[0-9]+$'
  AND CAST(a.ref_no AS UNSIGNED) > 0
  AND EXISTS (
    SELECT 1 FROM op_archive_item it
    WHERE it.archive_id = a.id
      AND it.del_flag = 0
      AND it.voucher_no REGEXP '^[0-9]+$'
      AND CAST(it.voucher_no AS UNSIGNED) = CAST(a.ref_no AS UNSIGNED)
  );

-- -----------------------------------------------------------------------------
-- B) paper_location 纸质位置补录：卷 → 盒 → 货架 六段链路。
--    仅补 paper_location 为空、且已绑定 box_id 的纸质卷。
--    六段顺序：库房 / 货架 / 排 / 列 / 层 / 盒号 —— 与 ShelfService 口径一致。
-- -----------------------------------------------------------------------------
UPDATE op_archive a
JOIN ar_archive_box bx ON bx.id = a.box_id AND bx.del_flag = 0
JOIN ar_shelf sh ON sh.id = bx.shelf_id AND sh.del_flag = 0
SET a.paper_location = CONCAT(
        '库房 ', IFNULL(sh.area_name, '待登记'),
        ' / 货架 ', COALESCE(bx.shelf_code, sh.shelf_code, '待登记'),
        ' / 第 ', IFNULL(sh.row_no, '—'), ' 排',
        ' / 第 ', IFNULL(sh.col_no, '—'), ' 列',
        ' / 第 ', IFNULL(sh.layer_no, '—'), ' 层',
        ' / 盒 ', bx.box_no),
    a.update_time = NOW()
WHERE (a.paper_location IS NULL OR a.paper_location = '')
  AND a.del_flag = 0
  AND a.carrier_type = 'PAPER'
  AND a.box_id IS NOT NULL;

-- -----------------------------------------------------------------------------
-- C) 回填结果核对（执行后人工看一眼，不写数据）
-- -----------------------------------------------------------------------------
SELECT
  COUNT(*) AS total,
  SUM(voucher_id IS NOT NULL) AS with_voucher_id,
  SUM(box_id IS NOT NULL) AS with_box,
  SUM(paper_location IS NOT NULL AND paper_location <> '') AS with_location,
  SUM(carrier_type = 'ELECTRONIC') AS electronic
FROM op_archive
WHERE del_flag = 0;
-- <<< END SOURCE: V1.4.0_backfill.sql

-- >>> BEGIN SOURCE: V1.5.0_einvoice.sql
-- =============================================================================
-- V1.5.0 数电票结构化归档
--
-- 对齐《电子凭证会计数据标准》与全电发票（数电票）要素：
-- 不存 PDF/OFD 影像了事，而是把 XML 结构化要素落库，供审计机读与原凭证关联。
-- =============================================================================

USE fssc_archive;

CREATE TABLE IF NOT EXISTS `ar_einvoice` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `invoice_no` varchar(32) NOT NULL COMMENT '发票号码（数电票20位）',
  `invoice_code` varchar(32) DEFAULT NULL COMMENT '发票代码（数电票可空）',
  `invoice_date` date DEFAULT NULL COMMENT '开票日期',
  `invoice_type` varchar(32) DEFAULT NULL COMMENT '发票类型：DIGITAL_INVOICE 等',
  `seller_name` varchar(200) DEFAULT NULL COMMENT '销售方名称',
  `seller_tax_no` varchar(32) DEFAULT NULL COMMENT '销售方纳税人识别号',
  `buyer_name` varchar(200) DEFAULT NULL COMMENT '购买方名称',
  `buyer_tax_no` varchar(32) DEFAULT NULL COMMENT '购买方纳税人识别号',
  `amount_excl_tax` decimal(18,2) DEFAULT NULL COMMENT '合计金额（不含税）',
  `tax_amount` decimal(18,2) DEFAULT NULL COMMENT '合计税额',
  `amount_incl_tax` decimal(18,2) DEFAULT NULL COMMENT '价税合计',
  `total_amount` decimal(18,2) DEFAULT NULL COMMENT '小写金额（兼容标准不同字段名）',
  `check_code` varchar(64) DEFAULT NULL COMMENT '校验码',
  `invoice_file_id` varchar(128) DEFAULT NULL COMMENT 'XML原文件ID（本地/来源系统）',
  `content_hash` varchar(64) DEFAULT NULL COMMENT 'XML内容哈希（SHA-256）',
  `voucher_no` varchar(64) DEFAULT NULL COMMENT '关联凭证号（穿透入口）',
  `voucher_id` bigint DEFAULT NULL COMMENT '关联凭证ID',
  `archive_id` bigint DEFAULT NULL COMMENT '关联档案卷ID',
  `submission_id` bigint DEFAULT NULL COMMENT '来源提交单ID',
  `channel_code` varchar(64) DEFAULT NULL COMMENT '入站通道编码',
  `raw_xml` mediumtext DEFAULT NULL COMMENT '原始XML（保留审计证据，控制长度）',
  `parse_status` varchar(16) NOT NULL DEFAULT 'PARSED' COMMENT '解析状态：PARSED/FAILED',
  `parse_message` varchar(500) DEFAULT NULL COMMENT '解析说明/失败原因',
  `created_by` bigint DEFAULT NULL COMMENT '上传人',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_invoice` (`tenant_id`, `invoice_no`, `del_flag`),
  KEY `idx_tenant_voucher` (`tenant_id`, `voucher_no`),
  KEY `idx_tenant_archive` (`tenant_id`, `archive_id`),
  KEY `idx_tenant_created` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='数电票结构化要素（电子凭证会计数据标准）';
-- <<< END SOURCE: V1.5.0_einvoice.sql

-- >>> BEGIN SOURCE: V1.6.0_four_nature.sql
-- =============================================================================
-- V1.6.0 四性检测（真实性 / 完整性 / 可用性 / 安全性）
--
-- 背景：原系统只有 MD5 完整性快照一维（op_archive.integrity_hash），
--       真实性、可用性、安全性无独立检测项与报告，无法支撑 GB/T 39784 测评举证。
-- 本表按「一次检测一行」留痕，四维各自记录结论与判定依据，报告文件路径落盘可下载。
--
-- 幂等：可重复执行。
-- =============================================================================

CREATE TABLE IF NOT EXISTS ar_four_nature_check (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id           BIGINT       NOT NULL COMMENT '租户ID',
    archive_id          BIGINT       NOT NULL COMMENT '档案卷ID（op_archive.id）',
    archive_no          VARCHAR(64)  DEFAULT NULL COMMENT '档案编号（冗余，便于列表展示）',
    check_no            VARCHAR(64)  NOT NULL COMMENT '检测批次号（FN+yyyyMMddHHmmss+序号）',
    check_time          DATETIME     NOT NULL COMMENT '检测时间',
    operator            VARCHAR(64)  DEFAULT NULL COMMENT '检测人',

    authenticity_status VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '真实性：PASS/WARN/FAIL',
    authenticity_detail VARCHAR(1000) DEFAULT NULL COMMENT '真实性判定依据',

    integrity_status    VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '完整性：PASS/WARN/FAIL',
    integrity_detail    VARCHAR(1000) DEFAULT NULL COMMENT '完整性判定依据',

    usability_status    VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '可用性：PASS/WARN/FAIL',
    usability_detail    VARCHAR(1000) DEFAULT NULL COMMENT '可用性判定依据',

    security_status     VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '安全性：PASS/WARN/FAIL',
    security_detail     VARCHAR(1000) DEFAULT NULL COMMENT '安全性判定依据',

    overall_status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '总判定：PASS/WARN/FAIL',
    score               INT          DEFAULT NULL COMMENT '得分（百分制，四维加权）',
    report_path         VARCHAR(500) DEFAULT NULL COMMENT '检测报告文件路径（HTML）',
    trigger_source      VARCHAR(32)  DEFAULT 'MANUAL' COMMENT '触发来源：MANUAL/ARCHIVE_GATE',

    create_time         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         DATETIME     DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
    del_flag            TINYINT      NOT NULL DEFAULT 0,

    PRIMARY KEY (id),
    KEY idx_fnc_tenant_archive (tenant_id, archive_id),
    KEY idx_fnc_check_no (check_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '档案四性检测记录';
-- <<< END SOURCE: V1.6.0_four_nature.sql

-- >>> BEGIN SOURCE: V1.7.0_evidence_download.sql
-- =============================================================================
-- V1.7.0 取证包下载留痕
--
-- 背景：取证包（审计/税务调阅导出）原先只把 print_status 置 PRINTED，
--       既不记"谁、什么时候、为什么用途、从哪个 IP"下载，也无法追溯外传范围，
--       不满足审计取证的使用留痕要求。
-- 本表按「一次下载一行」记录，与 ZIP 内的受控水印说明一一对应。
--
-- 幂等：可重复执行。
-- =============================================================================

CREATE TABLE IF NOT EXISTS ar_evidence_download (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id     BIGINT       NOT NULL COMMENT '租户ID',
    package_id    BIGINT       DEFAULT NULL COMMENT '取证包ID（ar_evidence_package.id）',
    package_no    VARCHAR(64)  NOT NULL COMMENT '取证包编号',
    operator      VARCHAR(64)  DEFAULT NULL COMMENT '下载人（账号）',
    operator_name VARCHAR(64)  DEFAULT NULL COMMENT '下载人姓名',
    purpose       VARCHAR(200) DEFAULT NULL COMMENT '调阅用途（审计/税务/内控等）',
    client_ip     VARCHAR(64)  DEFAULT NULL COMMENT '客户端IP',
    user_agent    VARCHAR(300) DEFAULT NULL COMMENT '客户端标识',
    file_count    INT          DEFAULT NULL COMMENT '包内文件数',
    download_time DATETIME     NOT NULL COMMENT '下载时间',

    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    del_flag      TINYINT      NOT NULL DEFAULT 0,

    PRIMARY KEY (id),
    KEY idx_ed_tenant_pkg (tenant_id, package_no),
    KEY idx_ed_time (download_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '取证包下载留痕';
-- <<< END SOURCE: V1.7.0_evidence_download.sql

-- >>> BEGIN SOURCE: V1.8.0_item_level_attachment.sql
-- =====================================================================
-- V1.8.0 附件挂接到「件」—— 从卷级单层改为「件级为主、卷级为辅」双层
--
-- 依据：
--   DA/T 94—2022《电子会计档案管理规范》16.1 c)：
--     「将同一凭证号的电子会计凭证拷贝至同一文件夹，并在文件夹内按
--       记账凭证、报销单、发票、其他附件的顺序排列，一个文件夹视为一件」
--   DA/T 22—2015《归档文件整理规则》3.3「件是归档文件的整理单位」、
--     5.1.1「正文、附件为一件」、5.1.2「正文在前，附件在后」
--
-- 结论：附件不是卷的附属物，而是「件」的组成部分，且件内有序。
-- 本次改造：
--   1) archive_attachment 增加 item_id / attach_level / sort_no / doc_role；
--   2) 把 op_archive_item.file_ids 里 local:{附件ID} 的反向字符串关系回填成外键；
--   3) item_id IS NULL 的行视为卷级附件（卷内目录、备考表、四性报告等整卷共用物）；
--   4) file_ids 保留为冗余投影（fileCount 由它派生），双写但不作为归属依据。
--
-- 兼容性：全部为可空列/带默认值列，旧代码不传 item_id 时落 VOLUME，行为不变。
-- 幂等性：ADD COLUMN 在重复执行时会报 1060，属预期；回填语句可重复执行。
-- =====================================================================

ALTER TABLE `archive_attachment`
  ADD COLUMN `item_id` bigint DEFAULT NULL COMMENT '所属卷内件 op_archive_item.id；NULL=卷级附件' AFTER `archive_id`,
  ADD COLUMN `attach_level` varchar(16) NOT NULL DEFAULT 'VOLUME' COMMENT '挂接层级：ITEM=件级 / VOLUME=卷级' AFTER `item_id`,
  ADD COLUMN `sort_no` int NOT NULL DEFAULT 0 COMMENT '件内顺序号（正文在前、附件在后）' AFTER `attach_level`,
  ADD COLUMN `doc_role` varchar(32) DEFAULT NULL COMMENT '件内角色：VOUCHER/EXPENSE/INVOICE/CONTRACT/OTHER' AFTER `sort_no`,
  ADD COLUMN `page_from` int DEFAULT NULL COMMENT '该附件在件内的起始页' AFTER `file_size`,
  ADD COLUMN `page_count` int DEFAULT NULL COMMENT '该附件页数' AFTER `page_from`,
  ADD INDEX `idx_item_id` (`item_id`);

-- ---------------------------------------------------------------------
-- 回填：把 op_archive_item.file_ids 中形如 local:123 的引用还原成 item_id。
-- 逗号串拆分用 1..20 的序号表，覆盖单件 20 个附件的常见规模；
-- 超出部分不影响正确性，仅留待下次补跑（脚本可重复执行）。
-- ---------------------------------------------------------------------
UPDATE `archive_attachment` a
JOIN (
  SELECT
    i.`id`                                                            AS item_id,
    CAST(SUBSTRING(SUBSTRING_INDEX(SUBSTRING_INDEX(i.`file_ids`, ',', n.n), ',', -1), 7) AS UNSIGNED) AS att_id,
    n.n                                                               AS ord
  FROM `op_archive_item` i
  JOIN (
    SELECT 1 AS n UNION ALL SELECT 2  UNION ALL SELECT 3  UNION ALL SELECT 4  UNION ALL SELECT 5
    UNION ALL SELECT 6  UNION ALL SELECT 7  UNION ALL SELECT 8  UNION ALL SELECT 9  UNION ALL SELECT 10
    UNION ALL SELECT 11 UNION ALL SELECT 12 UNION ALL SELECT 13 UNION ALL SELECT 14 UNION ALL SELECT 15
    UNION ALL SELECT 16 UNION ALL SELECT 17 UNION ALL SELECT 18 UNION ALL SELECT 19 UNION ALL SELECT 20
  ) n ON n.n <= LENGTH(i.`file_ids`) - LENGTH(REPLACE(i.`file_ids`, ',', '')) + 1
  WHERE i.`file_ids` IS NOT NULL
    AND i.`file_ids` <> ''
    AND SUBSTRING_INDEX(SUBSTRING_INDEX(i.`file_ids`, ',', n.n), ',', -1) LIKE 'local:%'
) t ON a.`id` = t.att_id
SET a.`item_id`      = t.item_id,
    a.`attach_level` = 'ITEM',
    a.`sort_no`      = t.ord;

-- 回填后自检：应为 0 行（存在 local 引用但没落到 item_id 的悬空关系）
SELECT a.`id`, a.`archive_id`, a.`file_name` AS `悬空附件`
FROM `archive_attachment` a
WHERE a.`attach_level` = 'VOLUME'
  AND EXISTS (
    SELECT 1 FROM `op_archive_item` i
    WHERE i.`archive_id` = a.`archive_id`
      AND i.`file_ids` LIKE CONCAT('%local:', a.`id`, '%')
  );
-- <<< END SOURCE: V1.8.0_item_level_attachment.sql

-- >>> BEGIN SOURCE: V1.9.0_standard_voucher.sql
USE fssc_archive;

CREATE TABLE IF NOT EXISTS `ar_standard_voucher` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `voucher_kind` varchar(32) NOT NULL COMMENT '电子凭证品类',
  `voucher_unique_no` varchar(160) NOT NULL COMMENT '品类内唯一编号或稳定组合键',
  `accounting_voucher_no` varchar(64) DEFAULT NULL,
  `voucher_no` varchar(64) DEFAULT NULL COMMENT '关联会计凭证号',
  `voucher_id` bigint DEFAULT NULL,
  `issue_date` date DEFAULT NULL,
  `amount` decimal(18,2) DEFAULT NULL,
  `tax_amount` decimal(18,2) DEFAULT NULL,
  `currency` varchar(8) DEFAULT NULL,
  `seller_name` varchar(200) DEFAULT NULL,
  `seller_tin` varchar(32) DEFAULT NULL,
  `buyer_name` varchar(200) DEFAULT NULL,
  `buyer_tin` varchar(32) DEFAULT NULL,
  `source_file_id` varchar(128) DEFAULT NULL,
  `content_hash` varchar(64) NOT NULL COMMENT '原始内容SHA-256',
  `archive_id` bigint DEFAULT NULL,
  `submission_id` bigint DEFAULT NULL,
  `channel_code` varchar(64) DEFAULT NULL,
  `raw_xml` mediumtext NOT NULL COMMENT '原始XML全文',
  `parse_status` varchar(16) NOT NULL DEFAULT 'PARSED',
  `parse_message` varchar(500) DEFAULT NULL,
  `verify_status` varchar(16) NOT NULL DEFAULT 'WARN',
  `verify_message` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_kind_voucher` (`tenant_id`, `voucher_kind`, `voucher_unique_no`),
  KEY `idx_tenant_voucher_no` (`tenant_id`, `voucher_no`),
  KEY `idx_tenant_voucher_id` (`tenant_id`, `voucher_id`),
  KEY `idx_tenant_created` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='电子凭证会计数据标准结构化台账';
-- <<< END SOURCE: V1.9.0_standard_voucher.sql

-- >>> BEGIN SOURCE: V1.9.1_archive_trust.sql
USE fssc_archive;

DELIMITER $$
CREATE PROCEDURE archive_add_trust_columns()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_status'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_status VARCHAR(16) NOT NULL DEFAULT 'NOT_CONFIGURED'
            COMMENT 'RFC3161时间戳状态' AFTER integrity_status;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_serial_number'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_serial_number VARCHAR(128) DEFAULT NULL
            COMMENT '时间戳序列号' AFTER tsa_status;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_issued_at'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_issued_at DATETIME DEFAULT NULL
            COMMENT '时间戳签发时间' AFTER tsa_serial_number;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_token'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_token MEDIUMBLOB DEFAULT NULL
            COMMENT 'RFC3161时间戳令牌' AFTER tsa_issued_at;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'tsa_message'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN tsa_message VARCHAR(500) DEFAULT NULL
            COMMENT '时间戳获取或验证说明' AFTER tsa_token;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'signature_status'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN signature_status VARCHAR(16) NOT NULL DEFAULT 'WARN'
            COMMENT 'PDF/OFD电子签名状态' AFTER tsa_message;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'signature_message'
    ) THEN
        ALTER TABLE op_archive ADD COLUMN signature_message VARCHAR(1000) DEFAULT NULL
            COMMENT '电子签名验签说明' AFTER signature_status;
    END IF;
END$$
DELIMITER ;

CALL archive_add_trust_columns();
DROP PROCEDURE IF EXISTS archive_add_trust_columns;
-- <<< END SOURCE: V1.9.1_archive_trust.sql

-- >>> BEGIN SOURCE: V1.9.2_archive_fulltext.sql
USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_archive_search (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    archive_id BIGINT NOT NULL,
    source_type VARCHAR(16) NOT NULL,
    source_id BIGINT NOT NULL,
    search_text TEXT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_search_source (tenant_id, source_type, source_id, archive_id),
    KEY idx_archive_search_archive (tenant_id, archive_id),
    FULLTEXT KEY ft_archive_search_text (search_text) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ITEM', id,
       CONCAT_WS(' ', NULLIF(TRIM(title), ''), NULLIF(TRIM(voucher_no), ''),
                 NULLIF(TRIM(bill_no), ''), NULLIF(TRIM(remark), '')), NOW()
FROM op_archive_item
WHERE del_flag = 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text);

INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ATTACHMENT', id,
       NULLIF(TRIM(file_name), ''), NOW()
FROM archive_attachment
WHERE file_name IS NOT NULL AND TRIM(file_name) <> ''
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text);
-- <<< END SOURCE: V1.9.2_archive_fulltext.sql

-- >>> BEGIN SOURCE: V1.9.3_metadata_archive_no.sql
USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_metadata_template (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    template_code VARCHAR(64) NOT NULL,
    template_name VARCHAR(120) NOT NULL,
    biz_type VARCHAR(64) NULL,
    fields_json LONGTEXT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_metadata_template_code (tenant_id, template_code),
    KEY idx_metadata_template_biz (tenant_id, biz_type, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案元数据模板';

CREATE TABLE IF NOT EXISTS ar_archive_metadata (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    archive_id BIGINT NOT NULL,
    template_id BIGINT NULL,
    field_code VARCHAR(64) NOT NULL,
    field_name VARCHAR(120) NOT NULL,
    field_type VARCHAR(16) NOT NULL DEFAULT 'text',
    required TINYINT NOT NULL DEFAULT 0,
    field_value VARCHAR(1000) NULL,
    sort_no INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_metadata_field (tenant_id, archive_id, field_code),
    KEY idx_archive_metadata_archive (tenant_id, archive_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案卷元数据值';

CREATE TABLE IF NOT EXISTS ar_archive_no_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    rule_code VARCHAR(64) NOT NULL,
    rule_name VARCHAR(120) NOT NULL,
    biz_type VARCHAR(64) NULL,
    template VARCHAR(300) NOT NULL,
    fond_no VARCHAR(32) NOT NULL DEFAULT '00',
    catalog_no VARCHAR(32) NOT NULL DEFAULT '01',
    enabled TINYINT NOT NULL DEFAULT 1,
    priority INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_no_rule_code (tenant_id, rule_code),
    KEY idx_archive_no_rule_match (tenant_id, enabled, priority)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档号生成规则';

DELIMITER $$
CREATE PROCEDURE archive_add_metadata_archive_no_columns()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_metadata' AND COLUMN_NAME = 'field_type'
    ) THEN
        ALTER TABLE ar_archive_metadata ADD COLUMN field_type VARCHAR(16) NOT NULL DEFAULT 'text'
            COMMENT '字段类型：text/number/date' AFTER field_name;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_metadata' AND COLUMN_NAME = 'required'
    ) THEN
        ALTER TABLE ar_archive_metadata ADD COLUMN required TINYINT NOT NULL DEFAULT 0
            COMMENT '是否必填' AFTER field_type;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive_item' AND COLUMN_NAME = 'archive_no'
    ) THEN
        ALTER TABLE op_archive_item ADD COLUMN archive_no VARCHAR(128) DEFAULT NULL
            COMMENT '件级档号' AFTER seq_no;
    END IF;
END$$
DELIMITER ;

CALL archive_add_metadata_archive_no_columns();
DROP PROCEDURE IF EXISTS archive_add_metadata_archive_no_columns;

UPDATE ar_metadata_template
SET tenant_id = 1
WHERE tenant_id = 999999
  AND template_code IN ('VOUCHER_BASIC', 'LEDGER_BASIC');

UPDATE ar_archive_no_rule
SET tenant_id = 1
WHERE tenant_id = 999999
  AND rule_code = 'DEFAULT';

INSERT IGNORE INTO ar_metadata_template
    (tenant_id, template_code, template_name, biz_type, fields_json, enabled)
VALUES
    (1, 'VOUCHER_BASIC', '会计凭证基础元数据', 'VOUCHER', '[{"code":"voucherNo","label":"凭证号","type":"text","required":true},{"code":"voucherDate","label":"凭证日期","type":"date","required":false},{"code":"amount","label":"金额","type":"number","required":false},{"code":"counterparty","label":"对方单位","type":"text","required":false},{"code":"invoiceNo","label":"发票号","type":"text","required":false}]', 1),
    (1, 'LEDGER_BASIC', '会计账簿基础元数据', 'LEDGER', '[{"code":"accountYear","label":"会计年度","type":"text","required":true},{"code":"accountPeriod","label":"会计期间","type":"text","required":false},{"code":"bookName","label":"账簿名称","type":"text","required":false}]', 1);

INSERT IGNORE INTO ar_archive_no_rule
    (tenant_id, rule_code, rule_name, biz_type, template, fond_no, catalog_no, enabled, priority)
VALUES
    (1, 'DEFAULT', '默认档号规则', NULL, '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}', '00', '01', 1, 0);

UPDATE ar_archive_no_rule
SET template = '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}'
WHERE tenant_id = 1 AND rule_code = 'DEFAULT'
  AND template = '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}';
-- <<< END SOURCE: V1.9.3_metadata_archive_no.sql

-- >>> BEGIN SOURCE: V1.9.4_archive_appraisal.sql
USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_archive_appraisal (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    appraisal_no VARCHAR(64) NOT NULL,
    archive_id BIGINT NOT NULL,
    decision VARCHAR(16) NOT NULL COMMENT 'DESTROY销毁/RETAIN续存',
    opinion VARCHAR(1000) NOT NULL,
    extend_years INT NULL,
    old_destroy_date DATE NOT NULL,
    new_destroy_date DATE NOT NULL,
    operator_id BIGINT NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_appraisal_no (tenant_id, appraisal_no),
    KEY idx_archive_appraisal_archive (tenant_id, archive_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案到期价值研判与续存台账';
-- <<< END SOURCE: V1.9.4_archive_appraisal.sql

-- >>> BEGIN SOURCE: V1.9.5_archive_notice.sql
USE fssc_archive;

CREATE TABLE IF NOT EXISTS ar_notice (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    notice_type VARCHAR(32) NOT NULL COMMENT 'BORROW_DUE_SOON临期/BORROW_OVERDUE逾期',
    biz_id BIGINT NOT NULL COMMENT '业务单据ID（借阅交接单）',
    archive_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    route VARCHAR(500) NOT NULL,
    dedup_key VARCHAR(160) NOT NULL,
    read_at DATETIME NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    del_flag TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_archive_notice_dedup (tenant_id, user_id, dedup_key),
    KEY idx_archive_notice_user (tenant_id, user_id, read_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案站内信与借阅提醒';
-- <<< END SOURCE: V1.9.5_archive_notice.sql

-- >>> BEGIN SOURCE: V1.9.6_archive_security_audit.sql
USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_audit_log_chain` (
  `id`            BIGINT PRIMARY KEY AUTO_INCREMENT,
  `tenant_id`     BIGINT NOT NULL,
  `chain_seq`     BIGINT NOT NULL COMMENT '租户内序号，0为创世锚点',
  `event_type`    VARCHAR(32) NOT NULL COMMENT 'GENESIS/OPERATION',
  `username`      VARCHAR(64) NOT NULL,
  `module`        VARCHAR(64) NOT NULL,
  `oper_type`     VARCHAR(32) NOT NULL,
  `target`        VARCHAR(512) NULL,
  `description`   VARCHAR(1024) NULL,
  `ip`            VARCHAR(64) NULL,
  `success`       TINYINT(1) NOT NULL DEFAULT 1,
  `error_message` VARCHAR(1024) NULL,
  `prev_hash`     CHAR(64) NOT NULL,
  `row_hash`      CHAR(64) NOT NULL,
  `signature`     CHAR(64) NOT NULL COMMENT 'HMAC-SHA256',
  `create_time`   DATETIME(6) NOT NULL,
  UNIQUE KEY `uk_audit_chain_seq` (`tenant_id`, `chain_seq`),
  KEY `idx_audit_chain_time` (`tenant_id`, `create_time`, `id`),
  KEY `idx_audit_chain_user` (`tenant_id`, `username`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='追加式操作审计哈希链';

DROP TRIGGER IF EXISTS `tr_ar_audit_chain_no_update`;
DROP TRIGGER IF EXISTS `tr_ar_audit_chain_no_delete`;
CREATE TRIGGER `tr_ar_audit_chain_no_update` BEFORE UPDATE ON `ar_audit_log_chain`
FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit chain is append-only';
CREATE TRIGGER `tr_ar_audit_chain_no_delete` BEFORE DELETE ON `ar_audit_log_chain`
FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit chain is append-only';

INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`)
SELECT 'SECURITY_OFFICER','安全保密员','账号安全策略与口令重置，不得兼任系统管理员或安全审计员','ACTIVE',1,'GENERIC'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='SECURITY_OFFICER');
INSERT INTO `sys_role` (`role_code`,`role_name`,`description`,`status`,`builtin`,`role_type`)
SELECT 'SECURITY_AUDITOR','安全审计员','只读查询并验证操作审计哈希链，不得兼任其他安全角色','ACTIVE',1,'GENERIC'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role` WHERE `role_code`='SECURITY_AUDITOR');

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:security:manage','安全保密管理','API',250,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:security:manage');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:audit:list','操作审计查询','API',260,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:audit:list');
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`) SELECT 'sys:audit:verify','审计链完整性验证','API',270,1 WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:audit:verify');

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`) SELECT 'securityAudit','操作审计','ROOT','/security/audit','fa-shield',850 WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='securityAudit');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'SECURITY_OFFICER',m.`menu_code` FROM `sys_menu` m WHERE m.`menu_code` IN ('SYS','sysUser','sysLoginLog') AND NOT EXISTS (SELECT 1 FROM `sys_role_menu` rm WHERE rm.`role_code`='SECURITY_OFFICER' AND rm.`menu_code`=m.`menu_code`);
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'SECURITY_OFFICER',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` IN ('sys:user:list','sys:role:list','sys:loginlog:list','sys:security:manage') AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='SECURITY_OFFICER' AND rp.`perm_code`=p.`perm_code`);
INSERT INTO `sys_role_menu` (`role_code`,`menu_code`) SELECT 'SECURITY_AUDITOR','securityAudit' WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='SECURITY_AUDITOR' AND `menu_code`='securityAudit');
INSERT INTO `sys_role_permission` (`role_code`,`perm_code`) SELECT 'SECURITY_AUDITOR',p.`perm_code` FROM `sys_permission` p WHERE p.`perm_code` IN ('sys:audit:list','sys:audit:verify') AND NOT EXISTS (SELECT 1 FROM `sys_role_permission` rp WHERE rp.`role_code`='SECURITY_AUDITOR' AND rp.`perm_code`=p.`perm_code`);
-- <<< END SOURCE: V1.9.6_archive_security_audit.sql

-- >>> BEGIN SOURCE: V1.9.7_archive_sm_crypto.sql
USE `fssc_archive`;

SET @audit_hash_algorithm_exists = (
  SELECT COUNT(*)
  FROM `information_schema`.`COLUMNS`
  WHERE `TABLE_SCHEMA` = DATABASE()
    AND `TABLE_NAME` = 'ar_audit_log_chain'
    AND `COLUMN_NAME` = 'hash_algorithm'
);
SET @audit_hash_algorithm_sql = IF(@audit_hash_algorithm_exists = 0,
  'ALTER TABLE `ar_audit_log_chain` ADD COLUMN `hash_algorithm` VARCHAR(16) NOT NULL DEFAULT ''SHA256'' COMMENT ''SHA256/SM3'' AFTER `event_type`',
  'SELECT 1');
PREPARE audit_hash_algorithm_stmt FROM @audit_hash_algorithm_sql;
EXECUTE audit_hash_algorithm_stmt;
DEALLOCATE PREPARE audit_hash_algorithm_stmt;
-- <<< END SOURCE: V1.9.7_archive_sm_crypto.sql

-- >>> BEGIN SOURCE: V1.9.9_archive_access_remark.sql
-- V1.9.9 调阅审批意见（驳回原因）
-- 背景：调阅申请驳回后只有结论没有原因，审批时间线无法回答“为什么不让看”。
-- 变更：archive_access_log 增加 approval_remark；驳回时由服务层强制非空。
-- 回滚：ALTER TABLE `archive_access_log` DROP COLUMN `approval_remark`;

ALTER TABLE `archive_access_log`
  ADD COLUMN `approval_remark` VARCHAR(256) DEFAULT NULL COMMENT '审批意见（驳回原因必填）' AFTER `approval_status`;
-- <<< END SOURCE: V1.9.9_archive_access_remark.sql

-- >>> BEGIN SOURCE: V2.0.0_voucher_governance.sql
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
-- <<< END SOURCE: V2.0.0_voucher_governance.sql

-- >>> BEGIN SOURCE: V2.1.0_reports.sql
-- =============================================================================
-- 第二轮功能完善 · R02 报表与清册
-- 说明：只新增脚本，不修改历史脚本；全部语句可重复执行。
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_report_file` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `report_type` varchar(32) NOT NULL COMMENT 'TRANSFER_LIST/HOLDING_LIST/DESTROY_LIST/ANNUAL',
  `report_no` varchar(64) NOT NULL COMMENT '清册编号',
  `title` varchar(200) NOT NULL COMMENT '清册标题',
  `params_json` text COMMENT '生成条件快照（年度、日期区间、批次号等）',
  `row_count` int NOT NULL DEFAULT 0,
  `file_name` varchar(255) DEFAULT NULL,
  `file_path` varchar(500) DEFAULT NULL COMMENT '服务端落盘路径',
  `file_hash` varchar(128) DEFAULT NULL,
  `format` varchar(16) NOT NULL DEFAULT 'CSV' COMMENT 'CSV/PDF',
  `generated_by` bigint DEFAULT NULL,
  `generated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_report_no` (`tenant_id`,`report_no`),
  KEY `idx_tenant_type_time` (`tenant_id`,`report_type`,`generated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='清册/报表生成记录';

-- 菜单种子：报表中心
INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'REPORT_CENTER','报表中心','ROOT','/reports','DataAnalysis',60,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='REPORT_CENTER');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','REPORT_CENTER'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='REPORT_CENTER');
-- <<< END SOURCE: V2.1.0_reports.sql

-- >>> BEGIN SOURCE: V2.2.0_box_operations.sql
-- =============================================================================
-- 第二轮功能完善 · R03 实体库房盒位操作
-- 说明：新增盒级操作台账与拆封权限点；不修改历史脚本。
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_box_operation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `box_id` bigint NOT NULL,
  `box_no` varchar(64) DEFAULT NULL,
  `action` varchar(16) NOT NULL COMMENT 'SEAL/UNSEAL/MOVE',
  `from_shelf_id` bigint DEFAULT NULL,
  `from_shelf_code` varchar(64) DEFAULT NULL,
  `to_shelf_id` bigint DEFAULT NULL,
  `to_shelf_code` varchar(64) DEFAULT NULL,
  `reason` varchar(500) DEFAULT NULL,
  `operator_id` bigint DEFAULT NULL,
  `acted_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_box` (`tenant_id`,`box_id`),
  KEY `idx_tenant_action_time` (`tenant_id`,`action`,`acted_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案盒级操作台账（封/拆/移库）';

-- 权限点：拆封（仅管理员/安全保密员默认持有）
INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:unseal','档案盒拆封','API',45,1,'拆封会破坏封盒完整性，必须记录原因'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:unseal');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:unseal'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:unseal');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'SECURITY_OFFICER','compliance:archive:unseal'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='SECURITY_OFFICER' AND `perm_code`='compliance:archive:unseal');
-- <<< END SOURCE: V2.2.0_box_operations.sql

-- >>> BEGIN SOURCE: V2.3.0_inventory.sql
-- =============================================================================
-- 第二轮功能完善 · R04 档案盘点
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_inventory_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `task_no` varchar(64) NOT NULL COMMENT '盘点任务号 PD-yyyyMMdd-001',
  `scope_type` varchar(16) NOT NULL COMMENT 'SHELF/BOX',
  `scope_id` bigint NOT NULL COMMENT '库位ID或盒ID',
  `scope_name` varchar(200) DEFAULT NULL COMMENT '库位号/盒号快照',
  `status` varchar(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/DONE/CANCELLED',
  `expected_count` int NOT NULL DEFAULT 0,
  `scanned_count` int NOT NULL DEFAULT 0,
  `present_count` int NOT NULL DEFAULT 0,
  `misplaced_count` int NOT NULL DEFAULT 0,
  `missing_count` int NOT NULL DEFAULT 0,
  `extra_count` int NOT NULL DEFAULT 0,
  `started_by` bigint DEFAULT NULL,
  `started_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `finished_at` datetime DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_task_no` (`tenant_id`,`task_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`,`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案盘点任务';

CREATE TABLE IF NOT EXISTS `ar_inventory_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `task_id` bigint NOT NULL,
  `archive_id` bigint DEFAULT NULL COMMENT '扫描到的卷；多出项也可能有值',
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `expected_box_id` bigint DEFAULT NULL,
  `expected_box_no` varchar(64) DEFAULT NULL,
  `expected_shelf_code` varchar(64) DEFAULT NULL,
  `actual_shelf_code` varchar(64) DEFAULT NULL,
  `result` varchar(16) NOT NULL COMMENT 'PRESENT/MISPLACED/MISSING/EXTRA',
  `scanned_at` datetime DEFAULT NULL,
  `operator_id` bigint DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_task` (`tenant_id`,`task_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案盘点明细';

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'INVENTORY','档案盘点','ROOT','/inventory','List',64,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='INVENTORY');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','INVENTORY'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='INVENTORY');
-- <<< END SOURCE: V2.3.0_inventory.sql

-- >>> BEGIN SOURCE: V2.4.0_security_levels.sql
-- =============================================================================
-- 第二轮功能完善 · R05 密级管理
-- 说明：新增档案密级、用户密级与密级变更记录；脚本可重复执行（MySQL 8）。
-- =============================================================================

USE `fssc_archive`;

-- 档案密级：PUBLIC/INTERNAL/CONFIDENTIAL/SECRET，历史数据按 INTERNAL 处理
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `op_archive` ADD COLUMN `security_level` varchar(16) NOT NULL DEFAULT ''INTERNAL'' COMMENT ''密级 PUBLIC/INTERNAL/CONFIDENTIAL/SECRET'' AFTER `archive_status`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'security_level');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 用户密级：决定可读的最高密级，默认 INTERNAL
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_user` ADD COLUMN `security_level` varchar(16) NOT NULL DEFAULT ''INTERNAL'' COMMENT ''用户密级'' AFTER `status`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'security_level');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `ar_security_level_change` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_id` bigint NOT NULL,
  `from_level` varchar(16) DEFAULT NULL,
  `to_level` varchar(16) NOT NULL,
  `reason` varchar(500) NOT NULL,
  `operator_id` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_time` (`tenant_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案密级变更记录';

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:security','密级管理','API',46,1,'调整档案密级与用户密级'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:security');

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'sys:user:update','用户编辑','API',23,1,'维护用户资料与密级'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='sys:user:update');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:security'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:security');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'SECURITY_OFFICER','compliance:archive:security'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='SECURITY_OFFICER' AND `perm_code`='compliance:archive:security');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','sys:user:update'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='sys:user:update');
-- <<< END SOURCE: V2.4.0_security_levels.sql

-- >>> BEGIN SOURCE: V2.5.0_preservation_integrity.sql
-- =============================================================================
-- 第二轮功能完善 · R06 长期保存与完整性巡检
-- =============================================================================

USE `fssc_archive`;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `op_archive` ADD COLUMN `preservation_status` varchar(16) NOT NULL DEFAULT ''NONE'' COMMENT ''长期保存状态 NONE/PRESERVED/FAILED'' AFTER `security_level`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'preservation_status');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `op_archive` ADD COLUMN `last_integrity_at` datetime DEFAULT NULL COMMENT ''最近一次完整性巡检时间'' AFTER `preservation_status`',
    'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive' AND COLUMN_NAME = 'last_integrity_at');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `ar_preservation_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `task_no` varchar(64) NOT NULL,
  `scope_year` int DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/DONE/CANCELLED',
  `total_count` int NOT NULL DEFAULT 0,
  `passed_count` int NOT NULL DEFAULT 0,
  `failed_count` int NOT NULL DEFAULT 0,
  `started_by` bigint DEFAULT NULL,
  `started_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `finished_at` datetime DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_task_no` (`tenant_id`,`task_no`),
  KEY `idx_tenant_time` (`tenant_id`,`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='长期保存执行任务';

CREATE TABLE IF NOT EXISTS `ar_preservation_check` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `task_id` bigint NOT NULL,
  `archive_id` bigint NOT NULL,
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `result` varchar(16) NOT NULL COMMENT 'PASS/FAIL',
  `dimensions_json` text COMMENT '元数据/文件/哈希/可读性/四性逐项结果',
  `fail_reason` varchar(500) DEFAULT NULL,
  `checked_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_task` (`tenant_id`,`task_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='长期保存逐卷检查项';

CREATE TABLE IF NOT EXISTS `ar_integrity_inspection` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `task_no` varchar(64) NOT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'DONE',
  `total_count` int NOT NULL DEFAULT 0,
  `matched_count` int NOT NULL DEFAULT 0,
  `mismatched_count` int NOT NULL DEFAULT 0,
  `started_by` bigint DEFAULT NULL,
  `started_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `finished_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_task_no` (`tenant_id`,`task_no`),
  KEY `idx_tenant_time` (`tenant_id`,`started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='完整性巡检任务';

CREATE TABLE IF NOT EXISTS `ar_integrity_inspection_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `inspection_id` bigint NOT NULL,
  `archive_id` bigint NOT NULL,
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `result` varchar(16) NOT NULL COMMENT 'MATCH/MISMATCH/SKIP',
  `stored_hash` varchar(128) DEFAULT NULL,
  `actual_hash` varchar(128) DEFAULT NULL,
  `detail` varchar(500) DEFAULT NULL,
  `checked_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_inspection` (`tenant_id`,`inspection_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='完整性巡检明细';

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'PRESERVATION','长期保存','ROOT','/preservation','FolderOpened',62,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='PRESERVATION');

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'INTEGRITY_INSPECTION','完整性巡检','ROOT','/integrity-inspection','Warning',66,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='INTEGRITY_INSPECTION');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','PRESERVATION'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='PRESERVATION');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','INTEGRITY_INSPECTION'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='INTEGRITY_INSPECTION');
-- <<< END SOURCE: V2.5.0_preservation_integrity.sql

-- >>> BEGIN SOURCE: V2.6.0_receipts.sql
-- =============================================================================
-- 第二轮功能完善 · R01 档案接收移交清单
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_archive_receipt` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `receipt_no` varchar(64) NOT NULL COMMENT '接收清单号 RECEIPT-yyyyMMdd-001',
  `from_party` varchar(200) NOT NULL COMMENT '移交部门/人',
  `to_party` varchar(200) NOT NULL COMMENT '接收人/档案室',
  `receipt_date` date NOT NULL COMMENT '接收日期',
  `status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/CONFIRMED',
  `item_count` int NOT NULL DEFAULT 0 COMMENT '总件数',
  `volume_count` int NOT NULL DEFAULT 0 COMMENT '总卷数',
  `remark` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `confirmed_by` bigint DEFAULT NULL,
  `confirmed_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_receipt_no` (`tenant_id`,`receipt_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`,`receipt_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案接收移交清单';

CREATE TABLE IF NOT EXISTS `ar_archive_receipt_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `receipt_id` bigint NOT NULL,
  `seq_no` int NOT NULL,
  `archive_id` bigint DEFAULT NULL,
  `archive_no` varchar(64) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `archive_type` varchar(32) DEFAULT NULL,
  `archive_year` int DEFAULT NULL,
  `volume_count` int NOT NULL DEFAULT 1,
  `page_count` int DEFAULT NULL,
  `box_no` varchar(64) DEFAULT NULL,
  `shelf_code` varchar(64) DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tenant_receipt` (`tenant_id`,`receipt_id`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案接收清单明细';

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:receipt:create','接收清单创建/编辑','API',47,1,'创建、编辑、删除接收清单'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:receipt:create');

INSERT INTO `sys_permission` (`perm_code`,`perm_name`,`perm_type`,`sort_no`,`builtin`,`description`)
SELECT 'compliance:archive:receipt:confirm','接收清单确认','API',48,1,'确认接收清单并生成交接台账'
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE `perm_code`='compliance:archive:receipt:confirm');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:receipt:create'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:receipt:create');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ADMIN','compliance:archive:receipt:confirm'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ADMIN' AND `perm_code`='compliance:archive:receipt:confirm');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARCHIVE_CLERK','compliance:archive:receipt:create'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARCHIVE_CLERK' AND `perm_code`='compliance:archive:receipt:create');

INSERT INTO `sys_role_permission` (`role_code`,`perm_code`)
SELECT 'ARCHIVE_CLERK','compliance:archive:receipt:confirm'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE `role_code`='ARCHIVE_CLERK' AND `perm_code`='compliance:archive:receipt:confirm');

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`,`visible`)
SELECT 'RECEIPT','档案接收','ROOT','/receipts','Tickets',58,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='RECEIPT');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','RECEIPT'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='RECEIPT');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ARCHIVE_CLERK','RECEIPT'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ARCHIVE_CLERK' AND `menu_code`='RECEIPT');
-- <<< END SOURCE: V2.6.0_receipts.sql

-- >>> BEGIN SOURCE: V2.7.0_search_index_enhance.sql
USE fssc_archive;

-- =============================================================================
-- 检索索引增强：卷级目录要素 + 卷级元数据著录值入库，件文本补件级档号；
-- 并为到期处置视图补 destroy_date 索引。
-- 幂等：索引存在即跳过；索引行按唯一键 upsert，可重复执行。
-- =============================================================================

SET SESSION group_concat_max_len = 60000;

DELIMITER $$
CREATE PROCEDURE archive_add_search_indexes()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'op_archive'
          AND INDEX_NAME = 'idx_t_tenant_destroy_date'
    ) THEN
        ALTER TABLE op_archive ADD KEY idx_t_tenant_destroy_date (tenant_id, destroy_date);
    END IF;
END$$
DELIMITER ;

CALL archive_add_search_indexes();
DROP PROCEDURE IF EXISTS archive_add_search_indexes;

-- 卷级目录要素：档案号／编码／关联单号／题名／关联ID
INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, id, 'ARCHIVE', id,
       CONCAT_WS(' ', NULLIF(TRIM(archive_no), ''), NULLIF(TRIM(archive_code), ''),
                 NULLIF(TRIM(ref_no), ''), NULLIF(TRIM(title), ''),
                 NULLIF(TRIM(related_ids), '')), NOW()
FROM op_archive
WHERE del_flag = 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text), created_at = VALUES(created_at);

-- 卷级元数据著录值：一卷一行，值为该卷全部著录字段文本
INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'METADATA', archive_id,
       GROUP_CONCAT(NULLIF(TRIM(field_value), '') ORDER BY sort_no SEPARATOR ' '), NOW()
FROM ar_archive_metadata
WHERE del_flag = 0
GROUP BY tenant_id, archive_id
HAVING SUM(CASE WHEN field_value IS NOT NULL AND TRIM(field_value) <> '' THEN 1 ELSE 0 END) > 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text), created_at = VALUES(created_at);

-- 件行重建：补入件级档号 archive_no（V1.9.3 新增列），其余口径与首次索引一致
INSERT INTO ar_archive_search
    (tenant_id, archive_id, source_type, source_id, search_text, created_at)
SELECT tenant_id, archive_id, 'ITEM', id,
       CONCAT_WS(' ', NULLIF(TRIM(title), ''), NULLIF(TRIM(voucher_no), ''),
                 NULLIF(TRIM(bill_no), ''), NULLIF(TRIM(archive_no), ''),
                 NULLIF(TRIM(remark), '')), NOW()
FROM op_archive_item
WHERE del_flag = 0
ON DUPLICATE KEY UPDATE search_text = VALUES(search_text), created_at = VALUES(created_at);
-- <<< END SOURCE: V2.7.0_search_index_enhance.sql

-- >>> BEGIN SOURCE: V2.8.0_archive_carrier.sql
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
-- <<< END SOURCE: V2.8.0_archive_carrier.sql

-- >>> BEGIN SOURCE: V2.8.0_archive_type_config.sql
-- =============================================================================
-- 会计档案管理系统 —— 档案类型可配置化迁移脚本
--
-- 新增 sys_archive_type 表，将原本硬编码在后端 ArchiveService.ARCHIVE_TYPES
-- 和前端 6+ 个 Vue 文件中的档案类型统一收口到数据库管理。
--
-- 幂等：CREATE TABLE IF NOT EXISTS / INSERT ... SELECT WHERE NOT EXISTS。
-- =============================================================================

USE `fssc_archive`;

-- ---------------------------------------------------------------------------
-- 1. 档案类型配置表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_archive_type` (
  `id`          BIGINT       PRIMARY KEY AUTO_INCREMENT,
  `type_code`   VARCHAR(32)  NOT NULL COMMENT '类型编码（大写英文，如 BILL / VOUCHER）',
  `label`       VARCHAR(64)  NOT NULL COMMENT '显示名称（中文）',
  `sort_order`  INT          NOT NULL DEFAULT 100 COMMENT '排序号，越小越靠前',
  `enabled`     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1=启用 0=禁用',
  `builtin`     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '内置类型禁删（与后端白名单同步）',
  `tenant_id`   BIGINT       NOT NULL DEFAULT 1 COMMENT '租户ID',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     DEFAULT NULL,
  UNIQUE KEY `uk_archive_type_code` (`type_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档案类型配置（替代硬编码 ARCHIVE_TYPES）';

-- ---------------------------------------------------------------------------
-- 2. 初始数据：从后端 ArchiveService.ARCHIVE_TYPES 白名单同步
--    builtin=1 标记为内置，禁止删除；标签取各页面最常用的中文名称。
-- ---------------------------------------------------------------------------
INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'BILL', '业务单据', 10, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'BILL');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'VOUCHER', '会计凭证', 20, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'VOUCHER');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'EXPENSE', '费用报销', 30, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'EXPENSE');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'PAYMENT', '付款凭证', 40, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'PAYMENT');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'CONTRACT', '合同', 50, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'CONTRACT');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'INVOICE', '发票', 60, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'INVOICE');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'REPORT', '报表', 70, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'REPORT');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'LEDGER', '会计账簿', 80, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'LEDGER');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'BANK_SLIP', '银行回单', 90, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'BANK_SLIP');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'SUPPLIER', '供应商载体', 100, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'SUPPLIER');

INSERT INTO `sys_archive_type` (`type_code`, `label`, `sort_order`, `enabled`, `builtin`)
SELECT 'OTHER', '其他', 999, 1, 1 WHERE NOT EXISTS (SELECT 1 FROM `sys_archive_type` WHERE `type_code` = 'OTHER');
-- <<< END SOURCE: V2.8.0_archive_type_config.sql

-- >>> BEGIN SOURCE: V2.8.1_security_officer_grants.sql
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
-- <<< END SOURCE: V2.8.1_security_officer_grants.sql

-- >>> BEGIN SOURCE: V2.8.2_archiver_access_grant.sql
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
-- <<< END SOURCE: V2.8.2_archiver_access_grant.sql

-- >>> BEGIN SOURCE: V2.8.3_access_grant_destroy_reject.sql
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
-- <<< END SOURCE: V2.8.3_access_grant_destroy_reject.sql

-- >>> BEGIN SOURCE: V2.9.0_logistics.sql
-- =============================================================================
-- 第二阶段 · 实物物流闭环（MySQL 8）
-- 幂等：CREATE TABLE IF NOT EXISTS / INSERT ... WHERE NOT EXISTS
-- =============================================================================

USE `fssc_archive`;

CREATE TABLE IF NOT EXISTS `ar_logistics` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `logistics_no` varchar(64) NOT NULL COMMENT '物流单号 WL-yyyyMMdd-001',
  `biz_type` varchar(16) NOT NULL DEFAULT 'BORROW' COMMENT 'BORROW/HANDOVER/DESTROY',
  `biz_id` bigint DEFAULT NULL COMMENT '关联业务单据ID',
  `archive_id` bigint NOT NULL COMMENT '关联案卷ID',
  `archive_no` varchar(64) DEFAULT NULL COMMENT '关联案卷号快照',
  `carrier` varchar(32) NOT NULL DEFAULT 'OTHER' COMMENT '承运商代码：SF/EMS/ZTO/YTO/STO/BEST/OTHER',
  `waybill_no` varchar(64) DEFAULT NULL COMMENT '快递运单号',
  `sender` varchar(100) NOT NULL COMMENT '寄件人/移交方',
  `receiver` varchar(100) NOT NULL COMMENT '收件人/接收方',
  `from_location` varchar(255) DEFAULT NULL COMMENT '寄出地点',
  `to_location` varchar(255) DEFAULT NULL COMMENT '收件地点',
  `status` varchar(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/PICKED/IN_TRANSIT/SIGNED/REJECTED/RETURNED',
  `signer` varchar(100) DEFAULT NULL COMMENT '签收人',
  `signed_at` datetime DEFAULT NULL COMMENT '签收时间',
  `trace_json` text DEFAULT NULL COMMENT '轨迹事件JSON数组',
  `remark` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_logistics_no` (`tenant_id`,`logistics_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`),
  KEY `idx_tenant_waybill` (`tenant_id`,`waybill_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='实物档案物流单';

INSERT INTO `sys_menu` (`menu_code`,`menu_name`,`parent_code`,`path`,`icon`,`sort_no`)
SELECT 'archiveLogistics','实物物流','ROOT','/logistics','fa-truck',75
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `menu_code`='archiveLogistics');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ADMIN','archiveLogistics'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ADMIN' AND `menu_code`='archiveLogistics');

INSERT INTO `sys_role_menu` (`role_code`,`menu_code`)
SELECT 'ARCHIVE_CLERK','archiveLogistics'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_menu` WHERE `role_code`='ARCHIVE_CLERK' AND `menu_code`='archiveLogistics');
-- <<< END SOURCE: V2.9.0_logistics.sql

-- >>> BEGIN SOURCE: V2.9.1_recycle_bin.sql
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
-- <<< END SOURCE: V2.9.1_recycle_bin.sql

-- >>> BEGIN SOURCE: V2.9.2_archive_approval.sql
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
-- <<< END SOURCE: V2.9.2_archive_approval.sql

-- >>> BEGIN SOURCE: V2.9.3_archive_perf_indexes.sql
-- =============================================================================
-- V2.9.3  大数据量查询性能优化（100 万卷压测实证）
--
-- 背景（2026-12-16 100 万数据压测）：
--   列表首页默认按创建时间倒序，现有索引 idx_t_del_comp_ct 把 company_id 放在
--   create_time 之前，而列表查询未带 company_id，导致 create_time 用不上，
--   触发全表 filesort（扫描约 47.8 万行），单次约 10 秒；慢查询占满 HikariCP
--   20 个连接后，高并发下大量请求报 Failed to obtain JDBC Connection。
--
-- 本次改动（纯索引 DDL，不改表数据、不改业务代码）：
--   ① idx_t_del_ct(tenant_id, del_flag, create_time)
--      覆盖列表默认排序 WHERE tenant_id=? AND del_flag=0 ORDER BY create_time DESC，
--      消除 filesort；同时被深分页、档号筛选共用。
--   ② idx_stats_status_year(tenant_id, archive_status, archive_year)
--      覆盖统计看板 GROUP BY archive_status + 年度过滤，改全表聚合为索引聚合。
--
-- 前置：V1.0.0_archive_baseline.sql（op_archive）
-- 幂等策略：先查 information_schema.STATISTICS，索引不存在才 ADD，可重复执行。
-- 在线 DDL：MySQL 8 InnoDB ADD INDEX 默认 ALGORITHM=INPLACE, LOCK=NONE，不锁写入。
-- 回滚：DROP INDEX idx_t_del_ct ON op_archive; DROP INDEX idx_stats_status_year ON op_archive;
-- =============================================================================

USE `fssc_archive`;

-- ① 列表默认排序索引
SET @idx1 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive'
    AND INDEX_NAME = 'idx_t_del_ct'
);
SET @sql1 = IF(@idx1 = 0,
  'ALTER TABLE `op_archive` ADD INDEX `idx_t_del_ct` (`tenant_id`, `del_flag`, `create_time`)',
  'SELECT ''idx_t_del_ct already exists'' AS msg'
);
PREPARE stmt1 FROM @sql1; EXECUTE stmt1; DEALLOCATE PREPARE stmt1;

-- ② 统计看板聚合索引
SET @idx2 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'op_archive'
    AND INDEX_NAME = 'idx_stats_status_year'
);
SET @sql2 = IF(@idx2 = 0,
  'ALTER TABLE `op_archive` ADD INDEX `idx_stats_status_year` (`tenant_id`, `archive_status`, `archive_year`)',
  'SELECT ''idx_stats_status_year already exists'' AS msg'
);
PREPARE stmt2 FROM @sql2; EXECUTE stmt2; DEALLOCATE PREPARE stmt2;

-- ③ 全局搜索 ar_archive_search 按创建时间倒序取 TopN。
--    注：LIKE 前导通配符本身用不上全文索引（本批造数词元高度重复，MATCH 反触发
--    FTS cache 溢出错误 188），故不加 FULLTEXT，改加 (tenant_id, created_at)
--    让 ORDER BY + LIMIT 走索引倒序、命中即停，避免全表 filesort。
SET @idx3 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_search'
    AND INDEX_NAME = 'idx_tenant_created'
);
SET @sql3 = IF(@idx3 = 0,
  'ALTER TABLE `ar_archive_search` ADD INDEX `idx_tenant_created` (`tenant_id`, `created_at`)',
  'SELECT ''idx_tenant_created already exists'' AS msg'
);
PREPARE stmt3 FROM @sql3; EXECUTE stmt3; DEALLOCATE PREPARE stmt3;

-- ④ 全局搜索全文臂：search_text 前缀索引。
--    配合 GlobalSearchService 的「前缀匹配优先」改造：用户输档号/单号前缀时走 range 索引，
--    实测该臂 2640ms → 20ms。前缀索引只索引每个词前 32 字符，性价比高。
SET @idx4 = (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ar_archive_search'
    AND INDEX_NAME = 'idx_search_text_prefix'
);
SET @sql4 = IF(@idx4 = 0,
  'ALTER TABLE `ar_archive_search` ADD INDEX `idx_search_text_prefix` (`search_text`(32))',
  'SELECT ''idx_search_text_prefix already exists'' AS msg'
);
PREPARE stmt4 FROM @sql4; EXECUTE stmt4; DEALLOCATE PREPARE stmt4;

-- 验证
SELECT TABLE_NAME, INDEX_NAME, COLUMN_NAME, SEQ_IN_INDEX
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'op_archive' AND INDEX_NAME IN ('idx_t_del_ct', 'idx_stats_status_year'))
    OR (TABLE_NAME = 'ar_archive_search' AND INDEX_NAME IN ('idx_tenant_created', 'idx_search_text_prefix')))
ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;
-- <<< END SOURCE: V2.9.3_archive_perf_indexes.sql
