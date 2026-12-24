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
-- Table structure for table `ar_handover`
--

DROP TABLE IF EXISTS `ar_handover`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_handover` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `handover_no` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '交接单号',
  `archive_id` bigint NOT NULL,
  `access_log_id` bigint DEFAULT NULL COMMENT '关联调阅申请',
  `action` varchar(16) COLLATE utf8mb4_general_ci NOT NULL COMMENT 'BORROW借出/RETURN归还/TRANSFER转移',
  `box_id` bigint DEFAULT NULL COMMENT '涉及档案盒',
  `shelf_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '交接时货架号快照',
  `from_party` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '交出方(部门/公司)',
  `to_party` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '接收方',
  `custodian_id` bigint DEFAULT NULL COMMENT '保管人(借出时=领用人,归还时=接收档案员)',
  `item_list` json DEFAULT NULL COMMENT '交接件清单',
  `due_at` datetime DEFAULT NULL COMMENT '应还时间',
  `actual_at` datetime DEFAULT NULL COMMENT '实际交接时间',
  `condition_check` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '归还状况:INTACT完好/DAMAGED破损/MISSING缺失',
  `receipt_file_id` bigint DEFAULT NULL COMMENT '交接回执文件ID',
  `status` varchar(24) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/COMPLETED/OVERDUE/CANCELLED',
  `operator_id` bigint DEFAULT NULL COMMENT '经办人',
  `remark` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_handover_no` (`tenant_id`,`handover_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`),
  KEY `idx_tenant_due` (`tenant_id`,`status`,`due_at`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='实物档案交接台账(借阅/归还/转移)';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_handover`
--

LOCK TABLES `ar_handover` WRITE;
/*!40000 ALTER TABLE `ar_handover` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_handover` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:57
