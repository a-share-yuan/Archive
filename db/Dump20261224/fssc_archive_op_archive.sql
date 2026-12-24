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
-- Table structure for table `op_archive`
--

DROP TABLE IF EXISTS `op_archive`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `op_archive` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` bigint NOT NULL COMMENT '租户ID【多租户隔离字段】',
  `archive_no` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '档案编号',
  `archive_code` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '档案编码(冗余)',
  `archive_type` varchar(20) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'BILL' COMMENT '档案类型:BILL单据/VOUCHER凭证/CONTRACT合同/REPORT报表/OTHER',
  `carrier_type` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PAPER' COMMENT '载体类型：PAPER 纸质（原件保管，归档前必须逐件编页）/ ELECTRONIC 电子（按件计数，不强制编页）',
  `archive_year` int DEFAULT NULL COMMENT '档案年度',
  `archive_period` varchar(20) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '档案期间(YYYY-MM)',
  `ref_id` bigint NOT NULL COMMENT '关联主键(单据ID/凭证ID)',
  `bill_id` bigint DEFAULT NULL COMMENT '来源单据ID',
  `voucher_id` bigint DEFAULT NULL COMMENT '来源凭证ID【凭证穿透的关键列】',
  `related_ids` varchar(1000) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '关联ID列表JSON',
  `ref_no` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '关联单号',
  `title` varchar(300) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '档案标题',
  `company_id` bigint DEFAULT NULL COMMENT '所属公司',
  `period_year` int DEFAULT NULL COMMENT '会计年度',
  `period_month` int DEFAULT NULL COMMENT '会计月份',
  `file_id` bigint DEFAULT NULL COMMENT '归档文件ID(sys_file)',
  `filing_user_id` bigint DEFAULT NULL COMMENT '归档人',
  `filing_time` datetime DEFAULT NULL COMMENT '归档时间',
  `retention_years` int DEFAULT '10' COMMENT '保管年限',
  `destroy_date` date DEFAULT NULL COMMENT '到期销毁日期',
  `integrity_hash` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '完整性哈希',
  `integrity_status` varchar(20) COLLATE utf8mb4_general_ci DEFAULT 'UNKNOWN' COMMENT '完整性状态:VERIFIED/MISMATCH/UNKNOWN',
  `tsa_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'NOT_CONFIGURED' COMMENT 'RFC3161时间戳状态',
  `tsa_serial_number` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '时间戳序列号',
  `tsa_issued_at` datetime DEFAULT NULL COMMENT '时间戳签发时间',
  `tsa_token` mediumblob COMMENT 'RFC3161时间戳令牌',
  `tsa_message` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '时间戳获取或验证说明',
  `signature_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'WARN' COMMENT 'PDF/OFD电子签名状态',
  `signature_message` varchar(1000) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '电子签名验签说明',
  `archive_status` varchar(20) COLLATE utf8mb4_general_ci DEFAULT 'PENDING' COMMENT '归档状态(流程轴):PENDING/ARCHIVING/ARCHIVED/DISPOSED',
  `security_level` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'INTERNAL' COMMENT '密级 PUBLIC/INTERNAL/CONFIDENTIAL/SECRET',
  `preservation_status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'NONE' COMMENT '长期保存状态 NONE/PRESERVED/FAILED',
  `last_integrity_at` datetime DEFAULT NULL COMMENT '最近一次完整性巡检时间',
  `lifecycle_stage` varchar(24) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'SUBMITTED' COMMENT '生命周期阶段:SUBMITTED/SORTED/ARCHIVING/SHELVED/IN_USE/DISPOSING/DISPOSED',
  `policy_mode` varchar(24) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '归档政策模式:LEGACY_PAPER(2014前)/ELECTRONIC_ONLY(仅电子)/DUAL/PAPER',
  `fascicle_count` int NOT NULL DEFAULT '0' COMMENT '分册数',
  `shelved_at` datetime DEFAULT NULL COMMENT '实物入柜时间',
  `last_handover_id` bigint DEFAULT NULL COMMENT '最近一次实物交接单ID',
  `archived_at` datetime DEFAULT NULL COMMENT '归档时间',
  `destroyed_at` datetime DEFAULT NULL COMMENT '销毁时间',
  `status` varchar(20) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'FILED' COMMENT '保管处置状态:FILED已归档/EXPIRED到期/DESTROYED已销毁',
  `remark` varchar(500) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `del_flag` tinyint NOT NULL DEFAULT '0',
  `proc_inst_id` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT 'source wf process instance id',
  `paper_keeper_company_id` bigint DEFAULT NULL COMMENT '原件保管单位；非集中模式必填，集中模式为空',
  `paper_location` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '原件存放位置（非集中模式的原单位库房/柜位）',
  `box_id` bigint DEFAULT NULL COMMENT '所属档案盒ID（独立档案系统新增，取件链路：卷→盒→库位）',
  `scheme_no` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '归档方案编号（独立档案系统新增，落行便于核对归档标准）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_archive_no` (`tenant_id`,`archive_no`),
  KEY `idx_tenant` (`tenant_id`),
  KEY `idx_tenant_ref` (`tenant_id`,`archive_type`,`ref_id`),
  KEY `idx_proc_inst_id` (`proc_inst_id`),
  KEY `idx_tenant_owner` (`tenant_id`,`filing_user_id`),
  KEY `idx_tenant_bill` (`tenant_id`,`bill_id`,`archive_type`),
  KEY `idx_t_del_comp_ct` (`tenant_id`,`del_flag`,`company_id`,`create_time`),
  KEY `idx_t_del_comp_status` (`tenant_id`,`del_flag`,`company_id`,`archive_status`,`archived_at`),
  KEY `idx_t_del_comp_status_ct` (`tenant_id`,`del_flag`,`company_id`,`archive_status`,`create_time`),
  KEY `idx_t_del_status` (`tenant_id`,`del_flag`,`archive_status`),
  KEY `idx_tenant_voucher` (`tenant_id`,`voucher_id`,`del_flag`),
  KEY `idx_tenant_ref_no` (`tenant_id`,`ref_no`),
  KEY `idx_tenant_box` (`tenant_id`,`box_id`),
  KEY `idx_tenant_lifecycle` (`tenant_id`,`lifecycle_stage`,`del_flag`),
  KEY `idx_tenant_policy` (`tenant_id`,`policy_mode`),
  KEY `idx_t_tenant_destroy_date` (`tenant_id`,`destroy_date`),
  KEY `idx_t_del_ct` (`tenant_id`,`del_flag`,`create_time`),
  KEY `idx_stats_status_year` (`tenant_id`,`archive_status`,`archive_year`)
) ENGINE=InnoDB AUTO_INCREMENT=35 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='档案案卷主表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `op_archive`
--

LOCK TABLES `op_archive` WRITE;
/*!40000 ALTER TABLE `op_archive` DISABLE KEYS */;
/*!40000 ALTER TABLE `op_archive` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-24 13:17:06
