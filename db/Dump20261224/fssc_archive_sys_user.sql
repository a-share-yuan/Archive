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
-- Table structure for table `sys_user`
--

DROP TABLE IF EXISTS `sys_user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sys_user` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(64) NOT NULL COMMENT '登录名',
  `password_hash` varchar(256) NOT NULL COMMENT 'BCrypt 加盐口令',
  `real_name` varchar(64) DEFAULT NULL COMMENT '姓名',
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
  `security_level` varchar(16) NOT NULL DEFAULT 'INTERNAL' COMMENT '用户密级',
  `tenant_id` bigint NOT NULL DEFAULT '1' COMMENT '租户ID',
  `data_scope` int NOT NULL DEFAULT '1' COMMENT '数据范围1-5',
  `company_id` bigint DEFAULT NULL COMMENT '当前纳税主体',
  `dept_id` bigint DEFAULT NULL COMMENT '部门ID',
  `pwd_updated_time` datetime DEFAULT NULL COMMENT '最近口令更新时间（有效期基准）',
  `fail_count` int NOT NULL DEFAULT '0' COMMENT '连续口令失败次数',
  `locked_until` datetime DEFAULT NULL COMMENT '锁定截止时间',
  `last_login_time` datetime DEFAULT NULL COMMENT '最近登录时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT NULL,
  `del_flag` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB AUTO_INCREMENT=39 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统用户（照搬BCP bcp_portal_user）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sys_user`
--

LOCK TABLES `sys_user` WRITE;
/*!40000 ALTER TABLE `sys_user` DISABLE KEYS */;
INSERT INTO `sys_user` VALUES (1,'admin','$2a$10$RDjVKnnI1HG7.H14XF/EN.4AmCeI0C.4T5htqn5viSAn/nJIZCYwu','系统管理员','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-11-25 16:12:05',0,NULL,'2026-12-24 13:08:05','2026-11-25 16:12:05','2026-12-24 13:08:05',0),(23,'arc_test_sysadmin','$2a$10$eu.5FF2b/U9eAZyHvNfBcerYoteSTmfgN4PrNgdqMAdDrCqp9meFG','测试系统管理员','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 13:15:38','2026-12-01 00:12:48','2026-12-18 13:15:38',0),(24,'arc_test_archiver','$2a$10$RH.0quNhFKZVbXkIxE16JOkQx3PU4wGpR0jQCvrJF2KFnoEfPVVbG','档案整编员 陈岚','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-12 15:04:07',0,NULL,'2026-12-24 10:24:55','2026-12-01 00:13:43','2026-12-24 10:24:55',0),(25,'arc_test_requester','$2a$10$1FNitSITisLK6xd9veEtEuCBFWMSMo9ecWufwkS8b4EvqlmPIAis.','借阅申请人 周敏','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-17 19:37:19','2026-12-01 00:13:44','2026-12-17 19:37:19',0),(26,'arc_test_access_approver','$2a$10$aGMOkBXiGwnK6IFEKvUyk..JuY2stLJbul9gC7TEQrJmxC8C2/byO','借阅审批员 林洁','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-24 10:21:13','2026-12-01 00:13:44','2026-12-24 10:21:12',0),(27,'arc_test_destroy_applicant','$2a$10$EAZXzkZy4ohm90lUsJuLCeMcIZnh6KKacGQlAP8P2TTxdFejL8chO','销毁申请人 赵宁','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-24 09:54:39','2026-12-01 00:13:44','2026-12-24 09:54:38',0),(28,'arc_test_reviewer_1','$2a$10$2AUmJvUR5Ug0EgrVBFKKpuPUOQ3BF28/8U/0LiMrvvJE1kNosmJ42','销毁一审员 钱进','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-24 10:21:13','2026-12-01 00:13:44','2026-12-24 10:21:12',0),(29,'arc_test_reviewer_2','$2a$10$mrB79c7KI2ZkZ2Fbs4rgVOA/1jJVVVai3nBnqeLpDVYPuGC9fJcWK','销毁二审员 孙磊','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 10:23:31','2026-12-01 00:13:44','2026-12-18 10:23:30',0),(30,'arc_test_supervisor','$2a$10$VaocWTl4g4dcTcR50sU3Oud0H10u541iw6OpLX4spzWo3WlRD92ha','销毁监督员 吴桐','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 11:50:01','2026-12-01 00:13:45','2026-12-18 11:50:00',0),(31,'arc_test_destroy_executor','$2a$10$QgyiAT1I4zd2XPVj2zMBReITfdN2JfSI3C/tG7Ljr9y9wznmpVFpm','销毁执行员 郑宇','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 11:53:10','2026-12-01 00:13:45','2026-12-18 11:53:10',0),(32,'arc_test_flow_approver','$2a$10$Sk5FxPYdfKY73nUu1URr7eO61XfCWXmORYlSB8/BBSQV5RykRIkwC','归档复核员 冯远','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-24 10:21:12','2026-12-01 00:13:45','2026-12-24 10:21:12',0),(33,'arc_test_rule_shelf','$2a$10$syZZP/qb0yR20Hg.mjdT7OivipprrhJveBfhjdsxhr7AfFJE7zr6O','规则库位员 许静','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-17 13:24:09','2026-12-01 00:13:45','2026-12-17 13:24:08',0),(34,'arc_test_readonly','$2a$10$6t/Ao/LKSlxQBaCBBZkdD.Qz/DsSboUPAYHnWtuse8PZH.e25lWA2','只读观察员 何悦','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 13:42:43','2026-12-01 00:13:45','2026-12-18 13:42:43',0),(35,'arc_test_security_officer','$2a$10$I.xQj.6ARp9PS7vFfJ7F5Ol97w2kEaQUAn5aFCiRZ24y5mMLF0QQe','安全保密员 沈安','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 13:07:38','2026-12-01 00:13:46','2026-12-18 13:07:38',0),(36,'arc_test_security_auditor','$2a$10$RVY/v2XsRnNswlrKxxxS8uybezsWsdv1AEOqMuQeIZCbPLubGhbVG','安全审计员 罗审','ACTIVE','INTERNAL',1,1,NULL,NULL,'2026-12-03 22:29:29',0,NULL,'2026-12-18 13:09:17','2026-12-01 00:13:46','2026-12-18 13:09:16',0);
/*!40000 ALTER TABLE `sys_user` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:15
