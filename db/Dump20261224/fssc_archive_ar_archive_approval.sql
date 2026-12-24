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
-- Table structure for table `ar_archive_approval`
--

DROP TABLE IF EXISTS `ar_archive_approval`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_archive_approval` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_id` bigint NOT NULL COMMENT '案卷ID（op_archive.id）',
  `round_no` int NOT NULL DEFAULT '1' COMMENT '审批轮次：同一卷每次执行归档加 1',
  `status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待审批/APPROVED通过/REJECTED驳回',
  `applicant_id` bigint DEFAULT NULL COMMENT '归档发起人（立卷人）userId，用于职责分离：本人不得审批本人发起',
  `approver_id` bigint DEFAULT NULL COMMENT '审批人 userId',
  `approver_name` varchar(64) DEFAULT NULL COMMENT '审批人姓名快照（人员改名后审批留痕不变）',
  `decided_at` datetime DEFAULT NULL COMMENT '审批结论时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '审批意见（驳回时必填，不少于 5 字）',
  `source_type` varchar(16) NOT NULL DEFAULT 'LOCAL' COMMENT '结论来源：LOCAL 本机审批 / FSSC 会计系统流程回调',
  `proc_inst_id` varchar(64) DEFAULT NULL COMMENT '会计系统 FM_ARCHIVE 流程实例号（本机模式为空）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_archive_round` (`archive_id`,`round_no`),
  KEY `idx_tenant_status` (`tenant_id`,`status`),
  KEY `idx_tenant_archive` (`tenant_id`,`archive_id`)
) ENGINE=InnoDB AUTO_INCREMENT=33 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='归档审批单（本机审批与外部流程回调共用同一结论落点）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_archive_approval`
--

LOCK TABLES `ar_archive_approval` WRITE;
/*!40000 ALTER TABLE `ar_archive_approval` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_archive_approval` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:16:51
