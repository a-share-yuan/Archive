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
-- Table structure for table `sys_menu`
--

DROP TABLE IF EXISTS `sys_menu`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_menu` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码=前端路由 name',
  `menu_name` varchar(64) NOT NULL,
  `parent_code` varchar(64) NOT NULL DEFAULT 'ROOT',
  `path` varchar(128) DEFAULT NULL COMMENT '前端路由 path',
  `icon` varchar(64) DEFAULT NULL COMMENT '菜单图标（FA 4.7）',
  `sort_no` int NOT NULL DEFAULT '100',
  `visible` tinyint(1) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_menu_code` (`menu_code`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='菜单/权限项';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_menu`
--

LOCK TABLES `sys_menu` WRITE;
/*!40000 ALTER TABLE `sys_menu` DISABLE KEYS */;
INSERT INTO `sys_menu` VALUES (1,'voucherTrace','凭证穿透','ROOT','/voucher/trace','fa-search',10,1,'2026-11-25 16:12:05'),(2,'lifecycle','生命周期工作台','ROOT','/lifecycle','fa-tasks',20,1,'2026-11-25 16:12:05'),(3,'archiveFiling','归档整理','ROOT','/archive/filing','fa-archive',30,1,'2026-11-25 16:12:05'),(4,'archiveLibrary','档案库','ROOT','/archive/library','fa-book',40,1,'2026-11-25 16:12:05'),(5,'archiveAccess','借阅利用','ROOT','/archive/access','fa-exchange',50,1,'2026-11-25 16:12:05'),(6,'archiveDestroy','鉴定销毁','ROOT','/archive/destroy','fa-trash',60,1,'2026-11-25 16:12:05'),(7,'shelf','库位与档案盒','ROOT','/shelf','fa-building-o',70,1,'2026-11-25 16:12:05'),(8,'rule','归档规则','ROOT','/rule','fa-cog',80,1,'2026-11-25 16:12:05'),(9,'sysUser','用户管理','SYS','/sys/user','fa-users',90,1,'2026-11-25 16:12:05'),(10,'sysRole','角色管理','SYS','/sys/role','fa-user-secret',100,1,'2026-11-25 16:12:05'),(11,'sysMenu','菜单管理','SYS','/sys/menu','fa-bars',110,1,'2026-11-25 16:12:05'),(12,'sysPermission','权限点管理','SYS','/sys/permission','fa-key',120,1,'2026-11-25 16:12:05'),(13,'sysLoginLog','登录日志','SYS','/sys/login-log','fa-history',130,1,'2026-11-25 16:12:05'),(14,'SYS','系统管理','ROOT','/sys','fa-cogs',900,1,'2026-11-25 16:12:05'),(15,'securityAudit','操作审计','ROOT','/security/audit','fa-shield',850,1,'2026-11-29 05:45:21'),(16,'REPORT_CENTER','报表中心','ROOT','/reports','DataAnalysis',60,1,'2026-12-08 18:01:38'),(17,'INVENTORY','档案盘点','ROOT','/inventory','List',64,1,'2026-12-08 18:01:39'),(18,'PRESERVATION','长期保存','ROOT','/preservation','FolderOpened',62,1,'2026-12-08 18:01:39'),(19,'INTEGRITY_INSPECTION','完整性巡检','ROOT','/integrity-inspection','Warning',66,1,'2026-12-08 18:01:39'),(20,'RECEIPT','档案接收','ROOT','/receipts','Tickets',58,1,'2026-12-08 18:01:39'),(21,'archiveLogistics','实物物流','ROOT','/logistics','fa-truck',75,1,'2026-12-16 09:44:53'),(22,'archiveRecycle','回收站','ROOT','/recycle','fa-recycle',76,1,'2026-12-16 09:44:58');
/*!40000 ALTER TABLE `sys_menu` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:13:44
