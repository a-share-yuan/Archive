-- =============================================================================
-- V1.3.0 提交单附件
-- 收集阶段的上传附件独立于正式档案卷附件，提交单转卷前可增删；
-- 转卷后仅保留查阅，不再允许修改。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `ar_submission_file` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `tenant_id` BIGINT NOT NULL COMMENT '租户ID',
  `submission_id` BIGINT NOT NULL COMMENT '提交单ID',
  `file_name` VARCHAR(256) NOT NULL COMMENT '原始文件名',
  `stored_name` VARCHAR(128) NOT NULL COMMENT '存储文件名（随机的单段文件名）',
  `file_size` BIGINT DEFAULT NULL COMMENT '文件大小（字节）',
  `content_hash` VARCHAR(64) DEFAULT NULL COMMENT '内容哈希（SHA-256）',
  `created_by` BIGINT DEFAULT NULL COMMENT '上传人',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `del_flag` TINYINT NOT NULL DEFAULT 0 COMMENT '删除标记',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_submission` (`tenant_id`, `submission_id`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='提交单附件';