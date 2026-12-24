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
-- Table structure for table `sys_permission`
--

DROP TABLE IF EXISTS `sys_permission`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_permission` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `perm_code` varchar(96) NOT NULL COMMENT '权限码，如 compliance:archive:list',
  `perm_name` varchar(128) NOT NULL,
  `perm_type` varchar(16) NOT NULL DEFAULT 'BUTTON' COMMENT 'MENU/BUTTON/API/FIELD',
  `parent_code` varchar(96) DEFAULT NULL,
  `url_pattern` varchar(256) DEFAULT NULL COMMENT 'API 权限对应的 URL 模式',
  `http_method` varchar(16) DEFAULT NULL,
  `field_owner` varchar(64) DEFAULT NULL,
  `sort_no` int NOT NULL DEFAULT '100',
  `builtin` tinyint(1) NOT NULL DEFAULT '0',
  `description` varchar(256) DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_permission_code` (`perm_code`)
) ENGINE=InnoDB AUTO_INCREMENT=33 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权限点目录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_permission`
--

LOCK TABLES `sys_permission` WRITE;
/*!40000 ALTER TABLE `sys_permission` DISABLE KEYS */;
INSERT INTO `sys_permission` VALUES (1,'compliance:archive:list','档案查看','API',NULL,NULL,NULL,NULL,10,1,NULL,'2026-11-25 16:12:05'),(2,'compliance:archive:create','档案归档/编辑','API',NULL,NULL,NULL,NULL,20,1,NULL,'2026-11-25 16:12:05'),(3,'compliance:archive:archive','档案正式归档','API',NULL,NULL,NULL,NULL,30,1,NULL,'2026-11-25 16:12:05'),(4,'compliance:archive:destroy','档案销毁','API',NULL,NULL,NULL,NULL,40,1,NULL,'2026-11-25 16:12:05'),(5,'compliance:archiveaccess:list','借阅查看','API',NULL,NULL,NULL,NULL,50,1,NULL,'2026-11-25 16:12:05'),(6,'compliance:archiveaccess:request','借阅申请','API',NULL,NULL,NULL,NULL,60,1,NULL,'2026-11-25 16:12:05'),(7,'compliance:archiveaccess:approve','借阅审批','API',NULL,NULL,NULL,NULL,70,1,NULL,'2026-11-25 16:12:05'),(8,'compliance:archivedestroy:list','销毁鉴定查看','API',NULL,NULL,NULL,NULL,80,1,NULL,'2026-11-25 16:12:05'),(9,'sys:user:list','用户管理','API',NULL,NULL,NULL,NULL,200,1,NULL,'2026-11-25 16:12:05'),(10,'sys:role:list','角色管理','API',NULL,NULL,NULL,NULL,210,1,NULL,'2026-11-25 16:12:05'),(11,'sys:menu:list','菜单管理','API',NULL,NULL,NULL,NULL,220,1,NULL,'2026-11-25 16:12:05'),(12,'sys:permission:list','权限点管理','API',NULL,NULL,NULL,NULL,230,1,NULL,'2026-11-25 16:12:05'),(13,'sys:loginlog:list','登录日志查询','API',NULL,NULL,NULL,NULL,240,1,NULL,'2026-11-25 16:12:05'),(17,'sys:security:manage','安全保密管理','API',NULL,NULL,NULL,NULL,250,1,NULL,'2026-11-29 05:45:21'),(18,'sys:audit:list','操作审计查询','API',NULL,NULL,NULL,NULL,260,1,NULL,'2026-11-29 05:45:21'),(19,'sys:audit:verify','审计链完整性验证','API',NULL,NULL,NULL,NULL,270,1,NULL,'2026-11-29 05:45:21'),(20,'compliance:archiveattachment:list','档案附件查看','BUTTON',NULL,NULL,NULL,NULL,45,0,'测试环境初始化补齐','2026-12-01 00:13:41'),(21,'compliance:archiveattachment:create','档案附件维护','BUTTON',NULL,NULL,NULL,NULL,46,0,'测试环境初始化补齐','2026-12-01 00:13:41'),(22,'compliance:archiveattachment:delete','档案附件删除','BUTTON',NULL,NULL,NULL,NULL,47,0,'测试环境初始化补齐','2026-12-01 00:13:42'),(23,'compliance:archiveaccess:delete','调阅申请删除','BUTTON',NULL,NULL,NULL,NULL,75,0,'测试环境初始化补齐','2026-12-01 00:13:42'),(24,'compliance:archivedestroy:create','销毁申请登记','BUTTON',NULL,NULL,NULL,NULL,85,0,'测试环境初始化补齐','2026-12-01 00:13:42'),(25,'compliance:archivedestroy:approve','销毁申请审批','BUTTON',NULL,NULL,NULL,NULL,90,0,'测试环境初始化补齐','2026-12-01 00:13:42'),(26,'compliance:archivedestroy:execute','销毁执行','BUTTON',NULL,NULL,NULL,NULL,95,0,'测试环境初始化补齐','2026-12-01 00:13:42'),(27,'compliance:archive:unseal','档案盒拆封','API',NULL,NULL,NULL,NULL,45,1,'拆封会破坏封盒完整性，必须记录原因','2026-12-08 18:01:39'),(28,'compliance:archive:security','密级管理','API',NULL,NULL,NULL,NULL,46,1,'调整档案密级与用户密级','2026-12-08 18:01:39'),(29,'sys:user:update','用户编辑','API',NULL,NULL,NULL,NULL,23,1,'维护用户资料与密级','2026-12-08 18:01:39'),(30,'compliance:archive:receipt:create','接收清单创建/编辑','API',NULL,NULL,NULL,NULL,47,1,'创建、编辑、删除接收清单','2026-12-08 18:01:39'),(31,'compliance:archive:receipt:confirm','接收清单确认','API',NULL,NULL,NULL,NULL,48,1,'确认接收清单并生成交接台账','2026-12-08 18:01:39'),(32,'compliance:archive:approve','归档审批','API',NULL,NULL,NULL,NULL,45,1,'审批归档申请：通过即定稿归档，驳回退回待归档','2026-12-16 10:17:56');
/*!40000 ALTER TABLE `sys_permission` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:12:41
