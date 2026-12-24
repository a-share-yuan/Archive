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
-- Table structure for table `sys_role`
--

DROP TABLE IF EXISTS `sys_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_role` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `role_code` varchar(32) NOT NULL COMMENT '角色编码，ADMIN=内置管理员',
  `role_name` varchar(64) NOT NULL,
  `description` varchar(256) DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
  `builtin` tinyint(1) NOT NULL DEFAULT '0' COMMENT '内置角色禁删禁改编码',
  `role_type` varchar(16) NOT NULL DEFAULT 'BUSINESS' COMMENT 'GENERIC=通用角色/BUSINESS=业务角色',
  `parent_role_code` varchar(64) DEFAULT NULL COMMENT '继承的通用角色编码',
  `org_scope` varchar(256) DEFAULT NULL COMMENT '组织范围（空=不限）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_role_code` (`role_code`)
) ENGINE=InnoDB AUTO_INCREMENT=17 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统角色';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_role`
--

LOCK TABLES `sys_role` WRITE;
/*!40000 ALTER TABLE `sys_role` DISABLE KEYS */;
INSERT INTO `sys_role` VALUES (1,'ADMIN','系统管理员','内置管理员，全部权限','ACTIVE',1,'GENERIC',NULL,NULL,'2026-11-25 16:12:05',NULL),(2,'ARCHIVE_CLERK','档案管理员','归档/库位/借阅/销毁日常操作','ACTIVE',1,'BUSINESS',NULL,NULL,'2026-11-25 16:12:05',NULL),(3,'ARCHIVE_AUDITOR','审计查询员','只读凭证穿透与取证包','ACTIVE',1,'BUSINESS',NULL,NULL,'2026-11-25 16:12:05',NULL),(5,'SECURITY_OFFICER','安全保密员','账号安全策略与口令重置，不得兼任系统管理员或安全审计员','ACTIVE',1,'GENERIC',NULL,NULL,'2026-11-29 05:45:21',NULL),(6,'SECURITY_AUDITOR','安全审计员','只读查询并验证操作审计哈希链，不得兼任其他安全角色','ACTIVE',1,'GENERIC',NULL,NULL,'2026-11-29 05:45:21',NULL),(7,'ARC_T_ARCHIVER','测试档案整编员','负责手动建档、附件、分册、发起归档与入柜','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:42',NULL),(8,'ARC_T_ACCESS_REQUESTER','测试借阅申请人','负责发起电子或实物调阅申请','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:42',NULL),(9,'ARC_T_ACCESS_APPROVER','测试借阅审批员','负责调阅申请审批与访问授予','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:42',NULL),(10,'ARC_T_DESTROY_APPLICANT','测试销毁申请人','负责到期研判与销毁申请登记','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:42',NULL),(11,'ARC_T_DESTROY_REVIEWER','测试销毁复核员','两人分别完成销毁第一签与第二签','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:42',NULL),(12,'ARC_T_DESTROY_SUPERVISOR','测试销毁监督员','负责监销方案与销毁回执登记','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:43',NULL),(13,'ARC_T_DESTROY_EXECUTOR','测试销毁执行员','仅在回执齐备且取得独立授权后执行销毁','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:43',NULL),(14,'ARC_T_FLOW_APPROVER','测试归档复核员','负责归档流程复核；当前集成模式仅登记边界','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:43',NULL),(15,'ARC_T_RULE_SHELF','测试规则库位员','负责归档规则、货架和档案盒主数据','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:43',NULL),(16,'ARC_T_READONLY','测试只读观察员','用于菜单可见性、查询与越权负向验证','ACTIVE',0,'BUSINESS',NULL,NULL,'2026-12-01 00:13:43',NULL);
/*!40000 ALTER TABLE `sys_role` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:16:14
