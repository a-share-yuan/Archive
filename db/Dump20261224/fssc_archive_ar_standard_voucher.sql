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
-- Table structure for table `ar_standard_voucher`
--

DROP TABLE IF EXISTS `ar_standard_voucher`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_standard_voucher` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `voucher_kind` varchar(32) COLLATE utf8mb4_general_ci NOT NULL COMMENT '电子凭证品类',
  `voucher_unique_no` varchar(160) COLLATE utf8mb4_general_ci NOT NULL COMMENT '品类内唯一编号或稳定组合键',
  `accounting_voucher_no` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `voucher_no` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '关联会计凭证号',
  `voucher_id` bigint DEFAULT NULL,
  `issue_date` date DEFAULT NULL,
  `amount` decimal(18,2) DEFAULT NULL,
  `tax_amount` decimal(18,2) DEFAULT NULL,
  `currency` varchar(8) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `seller_name` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `seller_tin` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `buyer_name` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `buyer_tin` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `source_file_id` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `content_hash` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '原始内容SHA-256',
  `archive_id` bigint DEFAULT NULL,
  `submission_id` bigint DEFAULT NULL,
  `channel_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `raw_xml` mediumtext COLLATE utf8mb4_general_ci NOT NULL COMMENT '原始XML全文',
  `parse_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PARSED',
  `parse_message` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `verify_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'WARN',
  `verify_message` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  `dedup_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL / SUSPECT / CONFIRMED（人工确认非重复）',
  `dedup_hit_id` bigint DEFAULT NULL COMMENT '命中冲突的 ar_standard_voucher.id',
  `dedup_message` varchar(512) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `dedup_checked_at` datetime(6) DEFAULT NULL,
  `reconcile_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'UNCHECKED' COMMENT 'UNCHECKED / MATCH / DIFF / CONFIRMED',
  `reconcile_checked_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_kind_voucher` (`tenant_id`,`voucher_kind`,`voucher_unique_no`),
  KEY `idx_tenant_voucher_no` (`tenant_id`,`voucher_no`),
  KEY `idx_tenant_voucher_id` (`tenant_id`,`voucher_id`),
  KEY `idx_tenant_created` (`tenant_id`,`created_at`),
  KEY `idx_sv_dedup` (`tenant_id`,`dedup_status`),
  KEY `idx_sv_ticket` (`tenant_id`,`voucher_kind`,`seller_tin`,`amount`)
) ENGINE=InnoDB AUTO_INCREMENT=97 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='电子凭证会计数据标准结构化台账';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_standard_voucher`
--

LOCK TABLES `ar_standard_voucher` WRITE;
/*!40000 ALTER TABLE `ar_standard_voucher` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_standard_voucher` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:17:22
