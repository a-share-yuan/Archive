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
-- Table structure for table `sys_archive_type`
--

DROP TABLE IF EXISTS `sys_archive_type`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_archive_type` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `type_code` varchar(32) NOT NULL COMMENT '类型编码（大写英文，如 BILL / VOUCHER）',
  `label` varchar(64) NOT NULL COMMENT '显示名称（中文）',
  `sort_order` int NOT NULL DEFAULT '100' COMMENT '排序号，越小越靠前',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '1=启用 0=禁用',
  `builtin` tinyint(1) NOT NULL DEFAULT '0' COMMENT '内置类型禁删（与后端白名单同步）',
  `tenant_id` bigint NOT NULL DEFAULT '1' COMMENT '租户ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_archive_type_code` (`type_code`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='档案类型配置（替代硬编码 ARCHIVE_TYPES）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_archive_type`
--

LOCK TABLES `sys_archive_type` WRITE;
/*!40000 ALTER TABLE `sys_archive_type` DISABLE KEYS */;
INSERT INTO `sys_archive_type` VALUES (1,'BILL','业务单据',10,1,1,1,'2026-12-12 15:05:47',NULL),(2,'VOUCHER','会计凭证',20,1,1,1,'2026-12-12 15:05:47',NULL),(3,'EXPENSE','费用报销',30,1,1,1,'2026-12-12 15:05:47',NULL),(4,'PAYMENT','付款凭证',40,1,1,1,'2026-12-12 15:05:47',NULL),(5,'CONTRACT','合同',50,1,1,1,'2026-12-12 15:05:47',NULL),(6,'INVOICE','发票',60,1,1,1,'2026-12-12 15:05:47',NULL),(7,'REPORT','报表',70,1,1,1,'2026-12-12 15:05:47',NULL),(8,'LEDGER','会计账簿',80,1,1,1,'2026-12-12 15:05:47',NULL),(9,'BANK_SLIP','银行回单',90,1,1,1,'2026-12-12 15:05:47',NULL),(10,'SUPPLIER','供应商载体',100,1,1,1,'2026-12-12 15:05:47',NULL),(11,'OTHER','其他',999,1,1,1,'2026-12-12 15:05:47',NULL);
/*!40000 ALTER TABLE `sys_archive_type` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:12:26
