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
-- Table structure for table `ar_logistics`
--

DROP TABLE IF EXISTS `ar_logistics`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_logistics` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `logistics_no` varchar(64) NOT NULL COMMENT '物流单号 WL-yyyyMMdd-001',
  `biz_type` varchar(16) NOT NULL DEFAULT 'BORROW' COMMENT 'BORROW/HANDOVER/DESTROY',
  `biz_id` bigint DEFAULT NULL COMMENT '关联业务单据ID',
  `archive_id` bigint NOT NULL COMMENT '关联案卷ID',
  `archive_no` varchar(64) DEFAULT NULL COMMENT '关联案卷号快照',
  `carrier` varchar(32) NOT NULL DEFAULT 'OTHER' COMMENT '承运商代码：SF/EMS/ZTO/YTO/STO/BEST/OTHER',
  `waybill_no` varchar(64) DEFAULT NULL COMMENT '快递运单号',
  `sender` varchar(100) NOT NULL COMMENT '寄件人/移交方',
  `receiver` varchar(100) NOT NULL COMMENT '收件人/接收方',
  `from_location` varchar(255) DEFAULT NULL COMMENT '寄出地点',
  `to_location` varchar(255) DEFAULT NULL COMMENT '收件地点',
  `status` varchar(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/PICKED/IN_TRANSIT/SIGNED/REJECTED/RETURNED',
  `signer` varchar(100) DEFAULT NULL COMMENT '签收人',
  `signed_at` datetime DEFAULT NULL COMMENT '签收时间',
  `trace_json` text COMMENT '轨迹事件JSON数组',
  `remark` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_logistics_no` (`tenant_id`,`logistics_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`),
  KEY `idx_tenant_waybill` (`tenant_id`,`waybill_no`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='实物档案物流单';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_logistics`
--

LOCK TABLES `ar_logistics` WRITE;
/*!40000 ALTER TABLE `ar_logistics` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_logistics` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:30
