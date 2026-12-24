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
-- Table structure for table `ar_archive_rule`
--

DROP TABLE IF EXISTS `ar_archive_rule`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_archive_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `biz_type` varchar(32) COLLATE utf8mb4_general_ci NOT NULL COMMENT '业务类型（BILL/VOUCHER/CONTRACT/REPORT/ALL）',
  `rule_name` varchar(100) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '规则名称',
  `retention_years` int NOT NULL COMMENT '保管年限（会计档案管理办法：原始凭证/账簿 30 年、月/季报 10 年）',
  `group_rule` varchar(32) COLLATE utf8mb4_general_ci DEFAULT 'PER_YEAR' COMMENT '组卷规则：PER_YEAR按年/PER_MONTH按月/PER_COMPANY按公司',
  `numbering_rule` varchar(100) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '编号规则模板（占位符 {YEAR}{MONTH}{SEQ}）',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `effective_from` varchar(10) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '生效起（YYYY-MM-DD）',
  `effective_to` varchar(10) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '生效止（YYYY-MM-DD，空＝长期）',
  `remark` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_biz_type` (`tenant_id`,`biz_type`,`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='归档规则表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_archive_rule`
--

LOCK TABLES `ar_archive_rule` WRITE;
/*!40000 ALTER TABLE `ar_archive_rule` DISABLE KEYS */;
INSERT INTO `ar_archive_rule` VALUES (1,1,'BILL','原始凭证/报销单据',30,'PER_MONTH','DA-{YEAR}-{MONTH}-{SEQ}',1,NULL,NULL,'《会计档案管理办法》原始凭证 30 年；按月组卷','2026-11-25 14:41:46','2026-11-25 14:41:46',0),(2,1,'VOUCHER','会计凭证',30,'PER_MONTH','PZ-{YEAR}-{MONTH}-{SEQ}',1,NULL,NULL,'《会计档案管理办法》会计账簿 30 年','2026-11-25 14:41:46','2026-11-25 14:41:46',0),(3,1,'CONTRACT','合同',30,'PER_YEAR','HT-{YEAR}-{SEQ}',1,NULL,NULL,'合同类档案参照 30 年','2026-11-25 14:41:46','2026-11-25 14:41:46',0),(4,1,'REPORT','财务报表',10,'PER_YEAR','BB-{YEAR}-{SEQ}',1,NULL,NULL,'《会计档案管理办法》季度/半年度财务会计报告 10 年','2026-11-25 14:41:46','2026-11-25 14:41:46',0),(5,1,'ALL','通用兜底规则',10,'PER_YEAR','DA-{YEAR}-{SEQ}',1,NULL,NULL,'未匹配业务类型时的兜底规则','2026-11-25 14:41:46','2026-11-25 14:41:46',0),(6,1,'INVOICE','AP发票(含发货单)',30,'PER_MONTH','FP-{YEAR}-{MONTH}-{SEQ}',1,NULL,NULL,'PPT档案类型:AP发票（含以对方为准的发货单）；原始凭证30年','2026-11-25 14:42:21','2026-11-25 14:42:21',0);
/*!40000 ALTER TABLE `ar_archive_rule` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:16:25
