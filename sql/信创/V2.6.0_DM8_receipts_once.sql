-- =============================================================================
-- 第二轮功能完善 · R01 档案接收移交清单（DM8 一次性脚本）
-- =============================================================================

CREATE TABLE ar_archive_receipt (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  receipt_no varchar(64) NOT NULL,
  from_party varchar(200) NOT NULL,
  to_party varchar(200) NOT NULL,
  receipt_date date NOT NULL,
  status varchar(16) DEFAULT 'DRAFT' NOT NULL,
  item_count int DEFAULT 0 NOT NULL,
  volume_count int DEFAULT 0 NOT NULL,
  remark varchar(500) DEFAULT NULL,
  created_by BIGINT DEFAULT NULL,
  created_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  confirmed_by BIGINT DEFAULT NULL,
  confirmed_at datetime DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE ar_archive_receipt_item (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  receipt_id BIGINT NOT NULL,
  seq_no int NOT NULL,
  archive_id BIGINT DEFAULT NULL,
  archive_no varchar(64) DEFAULT NULL,
  title varchar(255) DEFAULT NULL,
  archive_type varchar(32) DEFAULT NULL,
  archive_year int DEFAULT NULL,
  volume_count int DEFAULT 1 NOT NULL,
  page_count int DEFAULT NULL,
  box_no varchar(64) DEFAULT NULL,
  shelf_code varchar(64) DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  PRIMARY KEY (id)
);
