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
-- Table structure for table `archive_access_log`
--

DROP TABLE IF EXISTS `archive_access_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `archive_access_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `access_no` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '调阅申请单号（JY+yyyyMMdd+流水）',
  `tenant_id` bigint DEFAULT NULL COMMENT '租户ID',
  `archive_id` bigint NOT NULL COMMENT '档案ID',
  `access_type` varchar(16) COLLATE utf8mb4_general_ci NOT NULL COMMENT '访问类型：VIEW/DOWNLOAD/PRINT',
  `access_medium` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'ELECTRONIC' COMMENT '查阅介质:ELECTRONIC电子/PHYSICAL实物',
  `handover_id` bigint DEFAULT NULL COMMENT '实物交接单ID(ar_handover.id)',
  `access_reason` varchar(256) COLLATE utf8mb4_general_ci NOT NULL COMMENT '调阅原因',
  `requester_id` bigint NOT NULL COMMENT '申请人ID',
  `approver_id` bigint DEFAULT NULL COMMENT '审批人ID',
  `approval_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PENDING' COMMENT '审批状态：PENDING/APPROVED/REJECTED',
  `approval_remark` varchar(256) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '审批意见（驳回原因必填）',
  `approved_at` datetime DEFAULT NULL COMMENT '审批时间',
  `accessed_at` datetime DEFAULT NULL COMMENT '实际调阅时间',
  `granted_at` datetime DEFAULT NULL COMMENT '授予访问时间（审批通过≠可读，授予后取阅端点才放行）',
  `granted_by` bigint DEFAULT NULL COMMENT '授予人ID（sys_user.id）',
  `ip_address` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT 'IP地址',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_archive_access_no` (`access_no`),
  KEY `idx_archive_id` (`archive_id`),
  KEY `idx_requester_id` (`requester_id`),
  KEY `idx_approval_status` (`approval_status`),
  KEY `idx_created_at` (`created_at`),
  KEY `idx_tal_tenant_status_ct` (`tenant_id`,`approval_status`,`created_at`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案调阅记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `archive_access_log`
--

LOCK TABLES `archive_access_log` WRITE;
/*!40000 ALTER TABLE `archive_access_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `archive_access_log` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:13:49
