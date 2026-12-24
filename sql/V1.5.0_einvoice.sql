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
