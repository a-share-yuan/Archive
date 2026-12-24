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
-- Table structure for table `ar_print_job`
--

DROP TABLE IF EXISTS `ar_print_job`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_print_job` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `print_no` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '打印批次号',
  `print_type` varchar(32) COLLATE utf8mb4_general_ci NOT NULL COMMENT 'BILL_COVER报账单封面/VOUCHER凭证/ARCHIVE_COVER归档封面/FASCICLE_LIST分册清单/INVOICE_LIST发票清单',
  `archive_id` bigint NOT NULL,
  `fascicle_id` bigint DEFAULT NULL,
  `submission_id` bigint DEFAULT NULL,
  `template_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `copies` int NOT NULL DEFAULT '1',
  `content_json` json DEFAULT NULL COMMENT '套打数据快照',
  `printed_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `operator_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_print_no` (`tenant_id`,`print_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_type` (`tenant_id`,`print_type`)
) ENGINE=InnoDB AUTO_INCREMENT=35 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案打印留痕';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_print_job`
--

LOCK TABLES `ar_print_job` WRITE;
/*!40000 ALTER TABLE `ar_print_job` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_print_job` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:16:35
