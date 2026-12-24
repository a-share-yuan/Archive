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
-- Table structure for table `ar_metadata_template`
--

DROP TABLE IF EXISTS `ar_metadata_template`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_metadata_template` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `template_code` varchar(64) NOT NULL,
  `template_name` varchar(120) NOT NULL,
  `biz_type` varchar(64) DEFAULT NULL,
  `fields_json` longtext,
  `enabled` tinyint NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_metadata_template_code` (`tenant_id`,`template_code`),
  KEY `idx_metadata_template_biz` (`tenant_id`,`biz_type`,`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='档案元数据模板';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_metadata_template`
--

LOCK TABLES `ar_metadata_template` WRITE;
/*!40000 ALTER TABLE `ar_metadata_template` DISABLE KEYS */;
INSERT INTO `ar_metadata_template` VALUES (1,1,'VOUCHER_BASIC','会计凭证基础元数据','VOUCHER','[{\"code\":\"voucherNo\",\"label\":\"凭证号\",\"type\":\"text\",\"required\":true},{\"code\":\"voucherDate\",\"label\":\"凭证日期\",\"type\":\"date\",\"required\":false},{\"code\":\"amount\",\"label\":\"金额\",\"type\":\"number\",\"required\":false},{\"code\":\"counterparty\",\"label\":\"对方单位\",\"type\":\"text\",\"required\":false},{\"code\":\"invoiceNo\",\"label\":\"发票号\",\"type\":\"text\",\"required\":false}]',1,'2026-11-27 14:03:56','2026-11-27 14:11:49',0),(2,1,'LEDGER_BASIC','会计账簿基础元数据','LEDGER','[{\"code\":\"accountYear\",\"label\":\"会计年度\",\"type\":\"text\",\"required\":true},{\"code\":\"accountPeriod\",\"label\":\"会计期间\",\"type\":\"text\",\"required\":false},{\"code\":\"bookName\",\"label\":\"账簿名称\",\"type\":\"text\",\"required\":false}]',1,'2026-11-27 14:03:56','2026-11-27 14:11:49',0);
/*!40000 ALTER TABLE `ar_metadata_template` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:46
