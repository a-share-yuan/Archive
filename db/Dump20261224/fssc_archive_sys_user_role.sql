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
-- Table structure for table `sys_user_role`
--

DROP TABLE IF EXISTS `sys_user_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_user_role` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(64) NOT NULL,
  `role_code` varchar(32) NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_role` (`username`,`role_code`)
) ENGINE=InnoDB AUTO_INCREMENT=56 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户-角色授权';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_user_role`
--

LOCK TABLES `sys_user_role` WRITE;
/*!40000 ALTER TABLE `sys_user_role` DISABLE KEYS */;
INSERT INTO `sys_user_role` VALUES (1,'admin','ADMIN','2026-11-25 16:12:05'),(41,'arc_test_sysadmin','ADMIN','2026-12-01 00:12:48'),(42,'arc_test_archiver','ARC_T_ARCHIVER','2026-12-01 00:13:43'),(43,'arc_test_requester','ARC_T_ACCESS_REQUESTER','2026-12-01 00:13:44'),(44,'arc_test_access_approver','ARC_T_ACCESS_APPROVER','2026-12-01 00:13:44'),(45,'arc_test_destroy_applicant','ARC_T_DESTROY_APPLICANT','2026-12-01 00:13:44'),(46,'arc_test_reviewer_1','ARC_T_DESTROY_REVIEWER','2026-12-01 00:13:44'),(47,'arc_test_reviewer_2','ARC_T_DESTROY_REVIEWER','2026-12-01 00:13:44'),(48,'arc_test_supervisor','ARC_T_DESTROY_SUPERVISOR','2026-12-01 00:13:45'),(49,'arc_test_destroy_executor','ARC_T_DESTROY_EXECUTOR','2026-12-01 00:13:45'),(50,'arc_test_flow_approver','ARC_T_FLOW_APPROVER','2026-12-01 00:13:45'),(51,'arc_test_rule_shelf','ARC_T_RULE_SHELF','2026-12-01 00:13:45'),(52,'arc_test_readonly','ARC_T_READONLY','2026-12-01 00:13:45'),(53,'arc_test_security_officer','SECURITY_OFFICER','2026-12-01 00:13:46'),(54,'arc_test_security_auditor','SECURITY_AUDITOR','2026-12-01 00:13:46');
/*!40000 ALTER TABLE `sys_user_role` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:20
