-- =============================================================================
-- 第二轮功能完善 · R06 长期保存与完整性巡检（DM8 一次性脚本）
-- =============================================================================

ALTER TABLE op_archive ADD COLUMN preservation_status varchar(16) DEFAULT 'NONE' NOT NULL;
ALTER TABLE op_archive ADD COLUMN last_integrity_at datetime DEFAULT NULL;

CREATE TABLE ar_preservation_task (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  task_no varchar(64) NOT NULL,
  scope_year int DEFAULT NULL,
  status varchar(16) DEFAULT 'RUNNING' NOT NULL,
  total_count int DEFAULT 0 NOT NULL,
  passed_count int DEFAULT 0 NOT NULL,
  failed_count int DEFAULT 0 NOT NULL,
  started_by BIGINT DEFAULT NULL,
  started_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  finished_at datetime DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE ar_preservation_check (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  task_id BIGINT NOT NULL,
  archive_id BIGINT NOT NULL,
  archive_no varchar(64) DEFAULT NULL,
  title varchar(255) DEFAULT NULL,
  result varchar(16) NOT NULL,
  dimensions_json text DEFAULT NULL,
  fail_reason varchar(500) DEFAULT NULL,
  checked_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE ar_integrity_inspection (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  task_no varchar(64) NOT NULL,
  status varchar(16) DEFAULT 'DONE' NOT NULL,
  total_count int DEFAULT 0 NOT NULL,
  matched_count int DEFAULT 0 NOT NULL,
  mismatched_count int DEFAULT 0 NOT NULL,
  started_by BIGINT DEFAULT NULL,
  started_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  finished_at datetime DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE ar_integrity_inspection_item (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  inspection_id BIGINT NOT NULL,
  archive_id BIGINT NOT NULL,
  archive_no varchar(64) DEFAULT NULL,
  title varchar(255) DEFAULT NULL,
  result varchar(16) NOT NULL,
  stored_hash varchar(128) DEFAULT NULL,
  actual_hash varchar(128) DEFAULT NULL,
  detail varchar(500) DEFAULT NULL,
  checked_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  PRIMARY KEY (id)
);
