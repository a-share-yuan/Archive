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
-- Table structure for table `ar_voucher_change_log`
--

DROP TABLE IF EXISTS `ar_voucher_change_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_voucher_change_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `biz_type` varchar(32) NOT NULL COMMENT 'STANDARD_VOUCHER / EINVOICE',
  `biz_id` bigint NOT NULL COMMENT 'ar_standard_voucher.id / ar_einvoice.id',
  `change_seq` bigint NOT NULL COMMENT '同一凭证内从 1 递增',
  `field_name` varchar(64) NOT NULL COMMENT '字段名（Java 属性名）',
  `field_label` varchar(64) DEFAULT NULL COMMENT '中文字段名，前端直接展示',
  `old_value` varchar(1024) DEFAULT NULL,
  `new_value` varchar(1024) DEFAULT NULL,
  `change_reason` varchar(256) DEFAULT NULL COMMENT '人工修正必填；系统重推记来源说明',
  `changed_by` bigint DEFAULT NULL,
  `changed_by_name` varchar(64) DEFAULT NULL,
  `changed_at` datetime(6) NOT NULL,
  `hash_algorithm` varchar(16) NOT NULL COMMENT 'SHA256 / SM3（随 archive.crypto.mode）',
  `prev_hash` char(64) NOT NULL,
  `row_hash` char(64) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_voucher_change_seq` (`tenant_id`,`biz_type`,`biz_id`,`change_seq`),
  KEY `idx_voucher_change_time` (`tenant_id`,`biz_type`,`biz_id`,`changed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='票面字段级变更留痕（追加式哈希链）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_voucher_change_log`
--

LOCK TABLES `ar_voucher_change_log` WRITE;
/*!40000 ALTER TABLE `ar_voucher_change_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_voucher_change_log` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:16:04
