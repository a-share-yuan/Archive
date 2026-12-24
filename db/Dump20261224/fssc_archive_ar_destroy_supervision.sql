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
-- Table structure for table `ar_destroy_supervision`
--

DROP TABLE IF EXISTS `ar_destroy_supervision`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_destroy_supervision` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `destroy_id` bigint NOT NULL COMMENT 'archive_destroy_approval.id',
  `supervisor_ids` json NOT NULL COMMENT '监销人ID列表',
  `supervision_opinion` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `destroy_method` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '销毁方式:SHRED焚烧/PULP化浆/ERASE擦除',
  `destroy_location` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `planned_count` int DEFAULT NULL COMMENT '应销毁件数',
  `actual_count` int DEFAULT NULL COMMENT '实销件数',
  `receipt_no` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '销毁回执号',
  `receipt_file_id` bigint DEFAULT NULL COMMENT '回执扫描件/电子件文件ID',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_destroy` (`tenant_id`,`destroy_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='销毁监销回执';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_destroy_supervision`
--

LOCK TABLES `ar_destroy_supervision` WRITE;
/*!40000 ALTER TABLE `ar_destroy_supervision` DISABLE KEYS */;
/*!40000 ALTER TABLE `ar_destroy_supervision` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:25
