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
-- Table structure for table `sys_role_permission`
--

DROP TABLE IF EXISTS `sys_role_permission`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_role_permission` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `role_code` varchar(32) NOT NULL,
  `perm_code` varchar(96) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_perm` (`role_code`,`perm_code`)
) ENGINE=InnoDB AUTO_INCREMENT=89 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-权限授权';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_role_permission`
--

LOCK TABLES `sys_role_permission` WRITE;
/*!40000 ALTER TABLE `sys_role_permission` DISABLE KEYS */;
INSERT INTO `sys_role_permission` VALUES (87,'ADMIN','compliance:archive:approve'),(79,'ADMIN','compliance:archive:receipt:confirm'),(78,'ADMIN','compliance:archive:receipt:create'),(75,'ADMIN','compliance:archive:security'),(73,'ADMIN','compliance:archive:unseal'),(77,'ADMIN','sys:user:update'),(48,'ARC_T_ACCESS_APPROVER','compliance:archive:list'),(50,'ARC_T_ACCESS_APPROVER','compliance:archiveaccess:approve'),(51,'ARC_T_ACCESS_APPROVER','compliance:archiveaccess:delete'),(49,'ARC_T_ACCESS_APPROVER','compliance:archiveaccess:list'),(45,'ARC_T_ACCESS_REQUESTER','compliance:archive:list'),(46,'ARC_T_ACCESS_REQUESTER','compliance:archiveaccess:list'),(47,'ARC_T_ACCESS_REQUESTER','compliance:archiveaccess:request'),(41,'ARC_T_ARCHIVER','compliance:archive:archive'),(40,'ARC_T_ARCHIVER','compliance:archive:create'),(39,'ARC_T_ARCHIVER','compliance:archive:list'),(86,'ARC_T_ARCHIVER','compliance:archiveaccess:list'),(43,'ARC_T_ARCHIVER','compliance:archiveattachment:create'),(44,'ARC_T_ARCHIVER','compliance:archiveattachment:delete'),(42,'ARC_T_ARCHIVER','compliance:archiveattachment:list'),(53,'ARC_T_DESTROY_APPLICANT','compliance:archive:create'),(52,'ARC_T_DESTROY_APPLICANT','compliance:archive:list'),(55,'ARC_T_DESTROY_APPLICANT','compliance:archivedestroy:create'),(54,'ARC_T_DESTROY_APPLICANT','compliance:archivedestroy:list'),(62,'ARC_T_DESTROY_EXECUTOR','compliance:archive:list'),(64,'ARC_T_DESTROY_EXECUTOR','compliance:archivedestroy:execute'),(63,'ARC_T_DESTROY_EXECUTOR','compliance:archivedestroy:list'),(56,'ARC_T_DESTROY_REVIEWER','compliance:archive:list'),(58,'ARC_T_DESTROY_REVIEWER','compliance:archivedestroy:approve'),(57,'ARC_T_DESTROY_REVIEWER','compliance:archivedestroy:list'),(60,'ARC_T_DESTROY_SUPERVISOR','compliance:archive:create'),(59,'ARC_T_DESTROY_SUPERVISOR','compliance:archive:list'),(61,'ARC_T_DESTROY_SUPERVISOR','compliance:archivedestroy:list'),(88,'ARC_T_FLOW_APPROVER','compliance:archive:approve'),(66,'ARC_T_FLOW_APPROVER','compliance:archive:archive'),(65,'ARC_T_FLOW_APPROVER','compliance:archive:list'),(69,'ARC_T_READONLY','compliance:archive:list'),(70,'ARC_T_READONLY','compliance:archiveaccess:list'),(72,'ARC_T_READONLY','compliance:archiveattachment:list'),(71,'ARC_T_READONLY','compliance:archivedestroy:list'),(68,'ARC_T_RULE_SHELF','compliance:archive:create'),(67,'ARC_T_RULE_SHELF','compliance:archive:list'),(16,'ARCHIVE_AUDITOR','compliance:archive:list'),(17,'ARCHIVE_AUDITOR','compliance:archiveaccess:list'),(18,'ARCHIVE_AUDITOR','compliance:archivedestroy:list'),(1,'ARCHIVE_CLERK','compliance:archive:archive'),(2,'ARCHIVE_CLERK','compliance:archive:create'),(3,'ARCHIVE_CLERK','compliance:archive:destroy'),(4,'ARCHIVE_CLERK','compliance:archive:list'),(81,'ARCHIVE_CLERK','compliance:archive:receipt:confirm'),(80,'ARCHIVE_CLERK','compliance:archive:receipt:create'),(5,'ARCHIVE_CLERK','compliance:archiveaccess:approve'),(6,'ARCHIVE_CLERK','compliance:archiveaccess:list'),(7,'ARCHIVE_CLERK','compliance:archiveaccess:request'),(8,'ARCHIVE_CLERK','compliance:archivedestroy:list'),(37,'SECURITY_AUDITOR','sys:audit:list'),(38,'SECURITY_AUDITOR','sys:audit:verify'),(82,'SECURITY_OFFICER','compliance:archive:list'),(76,'SECURITY_OFFICER','compliance:archive:security'),(74,'SECURITY_OFFICER','compliance:archive:unseal'),(30,'SECURITY_OFFICER','sys:loginlog:list'),(31,'SECURITY_OFFICER','sys:role:list'),(32,'SECURITY_OFFICER','sys:security:manage'),(33,'SECURITY_OFFICER','sys:user:list'),(83,'SECURITY_OFFICER','sys:user:update');
/*!40000 ALTER TABLE `sys_role_permission` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:10
