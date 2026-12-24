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
-- Table structure for table `sys_role_menu`
--

DROP TABLE IF EXISTS `sys_role_menu`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_role_menu` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `role_code` varchar(32) NOT NULL,
  `menu_code` varchar(64) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_menu` (`role_code`,`menu_code`)
) ENGINE=InnoDB AUTO_INCREMENT=88 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-菜单授权';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_role_menu`
--

LOCK TABLES `sys_role_menu` WRITE;
/*!40000 ALTER TABLE `sys_role_menu` DISABLE KEYS */;
INSERT INTO `sys_role_menu` VALUES (1,'ADMIN','archiveAccess'),(2,'ADMIN','archiveDestroy'),(3,'ADMIN','archiveFiling'),(4,'ADMIN','archiveLibrary'),(83,'ADMIN','archiveLogistics'),(85,'ADMIN','archiveRecycle'),(80,'ADMIN','INTEGRITY_INSPECTION'),(78,'ADMIN','INVENTORY'),(5,'ADMIN','lifecycle'),(79,'ADMIN','PRESERVATION'),(81,'ADMIN','RECEIPT'),(77,'ADMIN','REPORT_CENTER'),(6,'ADMIN','rule'),(7,'ADMIN','shelf'),(8,'ADMIN','SYS'),(9,'ADMIN','sysLoginLog'),(10,'ADMIN','sysMenu'),(11,'ADMIN','sysPermission'),(12,'ADMIN','sysRole'),(13,'ADMIN','sysUser'),(14,'ADMIN','voucherTrace'),(54,'ARC_T_ACCESS_APPROVER','archiveAccess'),(53,'ARC_T_ACCESS_APPROVER','archiveLibrary'),(52,'ARC_T_ACCESS_REQUESTER','archiveAccess'),(51,'ARC_T_ACCESS_REQUESTER','archiveLibrary'),(46,'ARC_T_ARCHIVER','archiveFiling'),(47,'ARC_T_ARCHIVER','archiveLibrary'),(48,'ARC_T_ARCHIVER','lifecycle'),(49,'ARC_T_ARCHIVER','shelf'),(50,'ARC_T_ARCHIVER','voucherTrace'),(56,'ARC_T_DESTROY_APPLICANT','archiveDestroy'),(55,'ARC_T_DESTROY_APPLICANT','archiveLibrary'),(63,'ARC_T_DESTROY_EXECUTOR','archiveDestroy'),(62,'ARC_T_DESTROY_EXECUTOR','archiveLibrary'),(58,'ARC_T_DESTROY_REVIEWER','archiveDestroy'),(57,'ARC_T_DESTROY_REVIEWER','archiveLibrary'),(60,'ARC_T_DESTROY_SUPERVISOR','archiveDestroy'),(59,'ARC_T_DESTROY_SUPERVISOR','archiveLibrary'),(61,'ARC_T_DESTROY_SUPERVISOR','lifecycle'),(87,'ARC_T_FLOW_APPROVER','archiveFiling'),(64,'ARC_T_FLOW_APPROVER','archiveLibrary'),(65,'ARC_T_FLOW_APPROVER','lifecycle'),(71,'ARC_T_READONLY','archiveAccess'),(72,'ARC_T_READONLY','archiveDestroy'),(70,'ARC_T_READONLY','archiveLibrary'),(74,'ARC_T_READONLY','lifecycle'),(76,'ARC_T_READONLY','rule'),(75,'ARC_T_READONLY','shelf'),(73,'ARC_T_READONLY','voucherTrace'),(66,'ARC_T_RULE_SHELF','archiveLibrary'),(69,'ARC_T_RULE_SHELF','lifecycle'),(68,'ARC_T_RULE_SHELF','rule'),(67,'ARC_T_RULE_SHELF','shelf'),(31,'ARCHIVE_AUDITOR','archiveLibrary'),(32,'ARCHIVE_AUDITOR','voucherTrace'),(16,'ARCHIVE_CLERK','archiveAccess'),(17,'ARCHIVE_CLERK','archiveDestroy'),(18,'ARCHIVE_CLERK','archiveFiling'),(19,'ARCHIVE_CLERK','archiveLibrary'),(84,'ARCHIVE_CLERK','archiveLogistics'),(86,'ARCHIVE_CLERK','archiveRecycle'),(20,'ARCHIVE_CLERK','lifecycle'),(82,'ARCHIVE_CLERK','RECEIPT'),(21,'ARCHIVE_CLERK','rule'),(22,'ARCHIVE_CLERK','shelf'),(23,'ARCHIVE_CLERK','voucherTrace'),(45,'SECURITY_AUDITOR','securityAudit'),(42,'SECURITY_OFFICER','SYS'),(43,'SECURITY_OFFICER','sysLoginLog'),(44,'SECURITY_OFFICER','sysUser');
/*!40000 ALTER TABLE `sys_role_menu` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:12:21
