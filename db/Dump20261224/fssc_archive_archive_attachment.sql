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
-- Table structure for table `archive_attachment`
--

DROP TABLE IF EXISTS `archive_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `archive_attachment` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `tenant_id` bigint DEFAULT NULL COMMENT '租户ID',
  `archive_id` bigint NOT NULL COMMENT '档案ID',
  `item_id` bigint DEFAULT NULL COMMENT '所属卷内件 op_archive_item.id；NULL=卷级附件',
  `attach_level` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'VOLUME' COMMENT '挂接层级：ITEM=件级 / VOLUME=卷级',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '件内顺序号（正文在前、附件在后）',
  `doc_role` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '件内角色：VOUCHER/EXPENSE/INVOICE/CONTRACT/OTHER',
  `file_type` varchar(32) COLLATE utf8mb4_general_ci NOT NULL COMMENT '文件类型：PDF/IMAGE/DOC',
  `file_name` varchar(256) COLLATE utf8mb4_general_ci NOT NULL COMMENT '文件名',
  `file_url` varchar(512) COLLATE utf8mb4_general_ci NOT NULL COMMENT '存储路径',
  `file_size` bigint NOT NULL COMMENT '文件大小（字节）',
  `page_from` int DEFAULT NULL COMMENT '该附件在件内的起始页',
  `page_count` int DEFAULT NULL COMMENT '该附件页数',
  `content_hash` varchar(128) COLLATE utf8mb4_general_ci NOT NULL COMMENT '内容哈希（SHA-256）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `del_flag` int NOT NULL DEFAULT '0' COMMENT '0=正常 1=回收站',
  `deleted_at` datetime DEFAULT NULL COMMENT '进入回收站时间',
  PRIMARY KEY (`id`),
  KEY `idx_archive_id` (`archive_id`),
  KEY `idx_file_type` (`file_type`),
  KEY `idx_item_id` (`item_id`)
) ENGINE=InnoDB AUTO_INCREMENT=86 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案附件表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `archive_attachment`
--

LOCK TABLES `archive_attachment` WRITE;
/*!40000 ALTER TABLE `archive_attachment` DISABLE KEYS */;
/*!40000 ALTER TABLE `archive_attachment` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:17:11
