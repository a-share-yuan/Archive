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
