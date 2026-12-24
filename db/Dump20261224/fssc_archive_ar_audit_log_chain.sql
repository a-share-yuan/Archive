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
-- Table structure for table `ar_audit_log_chain`
--

DROP TABLE IF EXISTS `ar_audit_log_chain`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ar_audit_log_chain` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL,
  `chain_seq` bigint NOT NULL COMMENT '租户内序号，0为创世锚点',
  `event_type` varchar(32) NOT NULL COMMENT 'GENESIS/OPERATION',
  `hash_algorithm` varchar(16) NOT NULL DEFAULT 'SHA256' COMMENT 'SHA256/SM3',
  `username` varchar(64) NOT NULL,
  `module` varchar(64) NOT NULL,
  `oper_type` varchar(32) NOT NULL,
  `target` varchar(512) DEFAULT NULL,
  `description` varchar(1024) DEFAULT NULL,
  `ip` varchar(64) DEFAULT NULL,
  `success` tinyint(1) NOT NULL DEFAULT '1',
  `error_message` varchar(1024) DEFAULT NULL,
  `prev_hash` char(64) NOT NULL,
  `row_hash` char(64) NOT NULL,
  `signature` char(64) NOT NULL COMMENT 'HMAC-SHA256',
  `create_time` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_audit_chain_seq` (`tenant_id`,`chain_seq`),
  KEY `idx_audit_chain_time` (`tenant_id`,`create_time`,`id`),
  KEY `idx_audit_chain_user` (`tenant_id`,`username`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=621 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='追加式操作审计哈希链';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ar_audit_log_chain`
--

LOCK TABLES `ar_audit_log_chain` WRITE;
/*!40000 ALTER TABLE `ar_audit_log_chain` DISABLE KEYS */;
INSERT INTO `ar_audit_log_chain` VALUES (619,1,0,'GENESIS','SHA256','SYSTEM','SYSTEM','GENESIS',NULL,NULL,NULL,1,NULL,'0000000000000000000000000000000000000000000000000000000000000000','b2de60efcc797ff0aa7ef22231662d799f7dfba8bae0514d2c8d84778c9ad1c5','e0ec9d4bef73a3c50ae56fa6052f96fef067beed044c592ee7969c18d856a99f','2026-12-24 13:08:05.255786'),(620,1,1,'OPERATION','SHA256','admin','ARCHIVE','QUERY','GET /api/tenant/archive/global/search','全局搜索','127.0.0.1',1,NULL,'b2de60efcc797ff0aa7ef22231662d799f7dfba8bae0514d2c8d84778c9ad1c5','ce9c691514744c414c3d910122b2d76faf786ef8382cb1477af61ebce1a9022a','a16374fb5ac44f35ffe46f8e5e05fa0700fad2cb5dc4b6e2ac785d7d58da36d1','2026-12-24 13:08:05.255786');
/*!40000 ALTER TABLE `ar_audit_log_chain` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:14:41
