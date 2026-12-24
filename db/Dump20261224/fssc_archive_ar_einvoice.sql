CREATE DATABASE  IF NOT EXISTS `fssc_archive` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;
USE `fssc_archive`;
-- MySQL dump 10.13  Distrib 8.0.46, for Win64 (x86_64)
--
-- Host: localhost      Database: fssc_archive
-- ------------------------------------------------------
-- Server version	8.0.46-0ubuntu0.22.04.6

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `ar_einvoice`
--

DROP TABLE IF EXISTS `ar_einvoice`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_einvoice` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `invoice_no` varchar(32) COLLATE utf8mb4_general_ci NOT NULL COMMENT '发票号码（数电票20位）',
  `invoice_code` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '发票代码（数电票可空）',
  `invoice_date` date DEFAULT NULL COMMENT '开票日期',
  `invoice_type` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '发票类型：DIGITAL_INVOICE 等',
  `seller_name` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '销售方名称',
  `seller_tax_no` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '销售方纳税人识别号',
  `buyer_name` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '购买方名称',
  `buyer_tax_no` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '购买方纳税人识别号',
  `amount_excl_tax` decimal(18,2) DEFAULT NULL COMMENT '合计金额（不含税）',
  `tax_amount` decimal(18,2) DEFAULT NULL COMMENT '合计税额',
  `amount_incl_tax` decimal(18,2) DEFAULT NULL COMMENT '价税合计',
  `total_amount` decimal(18,2) DEFAULT NULL COMMENT '小写金额（兼容标准不同字段名）',
  `check_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '校验码',
  `invoice_file_id` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT 'XML原文件ID（本地/来源系统）',
  `content_hash` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT 'XML内容哈希（SHA-256）',
  `voucher_no` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '关联凭证号（穿透入口）',
  `voucher_id` bigint DEFAULT NULL COMMENT '关联凭证ID',
  `archive_id` bigint DEFAULT NULL COMMENT '关联档案卷ID',
  `submission_id` bigint DEFAULT NULL COMMENT '来源提交单ID',
  `channel_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '入站通道编码',
  `raw_xml` mediumtext COLLATE utf8mb4_general_ci COMMENT '原始XML（保留审计证据，控制长度）',
  `parse_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PARSED' COMMENT '解析状态：PARSED/FAILED',
  `parse_message` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '解析说明/失败原因',
  `created_by` bigint DEFAULT NULL COMMENT '上传人',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '归档时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  `dedup_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL / SUSPECT / CONFIRMED（人工确认非重复）',
  `dedup_hit_id` bigint DEFAULT NULL,
  `dedup_message` varchar(512) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `dedup_checked_at` datetime(6) DEFAULT NULL,
  `reconcile_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'UNCHECKED',
  `reconcile_checked_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_invoice` (`tenant_id`,`invoice_no`,`del_flag`),
  KEY `idx_tenant_voucher` (`tenant_id`,`voucher_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_created` (`tenant_id`,`created_at`),
  KEY `idx_einv_dedup` (`tenant_id`,`dedup_status`),
  KEY `idx_einv_ticket` (`tenant_id`,`invoice_code`,`invoice_no`,`amount_incl_tax`)
) ENGINE=InnoDB AUTO_INCREMENT=19 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='数电票结构化要素（电子凭证会计数据标准）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_einvoice`
--

LOCK TABLES `ar_einvoice` WRITE;
/*!40000 ALTER TABLE `ar_einvoice` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_einvoice` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:13:07
