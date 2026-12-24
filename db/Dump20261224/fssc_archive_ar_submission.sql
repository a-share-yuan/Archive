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
-- Table structure for table `ar_submission`
--

DROP TABLE IF EXISTS `ar_submission`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_submission` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID',
  `submission_no` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '提交单号',
  `source_type` varchar(32) COLLATE utf8mb4_general_ci NOT NULL COMMENT '来源:FM1_1报账单/FM1_2 AP发票/FM1_3手工凭证/FM1_4非凭证单据/FM1_5合同/FM1_6 AP付款单/INBOUND外部推送',
  `external_key` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '外部系统业务幂等键(source_type+external_key唯一)',
  `channel_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '外部推送通道编码',
  `biz_type` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '业务类型',
  `biz_id` bigint DEFAULT NULL COMMENT '业务主键',
  `biz_no` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '业务单号',
  `title` varchar(300) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '标题',
  `archive_year` int DEFAULT NULL COMMENT '档案年度',
  `retention_years` int DEFAULT NULL COMMENT '保管年限',
  `carrier_type` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PAPER' COMMENT '载体:PAPER/ELECTRONIC',
  `file_manifest` json DEFAULT NULL COMMENT '文件清单(JSON数组:fileId/name/hash/size)',
  `policy_mode` varchar(24) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '政策判定结果(ArchivePolicyService写入)',
  `policy_checked_at` datetime DEFAULT NULL,
  `status` varchar(24) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'RECEIVED' COMMENT 'RECEIVED/CHECKED/CONVERTED/RETURNED/REJECTED',
  `lifecycle_stage` varchar(24) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '转成档案后回写的生命周期阶段',
  `archive_id` bigint DEFAULT NULL COMMENT '转换生成的档案卷ID',
  `return_reason` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT 'FM3-1退回原因',
  `returned_at` datetime DEFAULT NULL,
  `returned_by` bigint DEFAULT NULL,
  `submitter_id` bigint DEFAULT NULL COMMENT '提交人',
  `submitted_at` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_sub_no` (`tenant_id`,`submission_no`),
  UNIQUE KEY `uk_tenant_src_ext` (`tenant_id`,`source_type`,`external_key`),
  KEY `idx_tenant_status` (`tenant_id`,`status`,`del_flag`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='统一提交单(FM1-1~FM1-6+外部推送)';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_submission`
--

LOCK TABLES `ar_submission` WRITE;
/*!40000 ALTER TABLE `ar_submission` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_submission` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:15:54
