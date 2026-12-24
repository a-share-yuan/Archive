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
-- Table structure for table `ar_four_nature_check`
--

DROP TABLE IF EXISTS `ar_four_nature_check`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_four_nature_check` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `archive_id` bigint NOT NULL COMMENT '档案卷ID（op_archive.id）',
  `archive_no` varchar(64) DEFAULT NULL COMMENT '档案编号（冗余，便于列表展示）',
  `check_no` varchar(64) NOT NULL COMMENT '检测批次号（FN+yyyyMMddHHmmss+序号）',
  `check_time` datetime NOT NULL COMMENT '检测时间',
  `operator` varchar(64) DEFAULT NULL COMMENT '检测人',
  `authenticity_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '真实性：PASS/WARN/FAIL',
  `authenticity_detail` varchar(1000) DEFAULT NULL COMMENT '真实性判定依据',
  `integrity_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '完整性：PASS/WARN/FAIL',
  `integrity_detail` varchar(1000) DEFAULT NULL COMMENT '完整性判定依据',
  `usability_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '可用性：PASS/WARN/FAIL',
  `usability_detail` varchar(1000) DEFAULT NULL COMMENT '可用性判定依据',
  `security_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '安全性：PASS/WARN/FAIL',
  `security_detail` varchar(1000) DEFAULT NULL COMMENT '安全性判定依据',
  `overall_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '总判定：PASS/WARN/FAIL',
  `score` int DEFAULT NULL COMMENT '得分（百分制，四维加权）',
  `report_path` varchar(500) DEFAULT NULL COMMENT '检测报告文件路径（HTML）',
  `trigger_source` varchar(32) DEFAULT 'MANUAL' COMMENT '触发来源：MANUAL/ARCHIVE_GATE',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_fnc_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_fnc_check_no` (`check_no`)
) ENGINE=InnoDB AUTO_INCREMENT=32 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='档案四性检测记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_four_nature_check`
--

LOCK TABLES `ar_four_nature_check` WRITE;
/*!40000 ALTER TABLE `ar_four_nature_check` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_four_nature_check` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:15:02
