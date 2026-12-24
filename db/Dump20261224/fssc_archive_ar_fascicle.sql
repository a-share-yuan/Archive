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
-- Table structure for table `ar_fascicle`
--

DROP TABLE IF EXISTS `ar_fascicle`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_fascicle` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `archive_id` bigint NOT NULL COMMENT '所属档案卷',
  `fascicle_no` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '分册号(租户内唯一)',
  `fascicle_type` varchar(24) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'ARCHIVE' COMMENT 'ARCHIVE档案分册/INVOICE发票分册',
  `seq_no` int NOT NULL DEFAULT '1' COMMENT '册序号',
  `item_count` int NOT NULL DEFAULT '0' COMMENT '册内件数',
  `page_from` int DEFAULT NULL COMMENT '起页',
  `page_to` int DEFAULT NULL COMMENT '止页',
  `total_pages` int DEFAULT NULL,
  `cover_printed_at` datetime DEFAULT NULL COMMENT '封面打印时间',
  `list_printed_at` datetime DEFAULT NULL COMMENT '清单打印时间',
  `sealed` tinyint NOT NULL DEFAULT '0' COMMENT '是否已装订封册',
  `remark` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_fascicle_no` (`tenant_id`,`fascicle_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB AUTO_INCREMENT=31 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案分册';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_fascicle`
--

LOCK TABLES `ar_fascicle` WRITE;
/*!40000 ALTER TABLE `ar_fascicle` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_fascicle` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:05
