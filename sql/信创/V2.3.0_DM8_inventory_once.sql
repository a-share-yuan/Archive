-- 第二轮 · R04 档案盘点（DM8 一次性脚本）
CREATE TABLE ar_inventory_task (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  task_no varchar(64) NOT NULL,
  scope_type varchar(16) NOT NULL,
  scope_id BIGINT NOT NULL,
  scope_name varchar(200) DEFAULT NULL,
  status varchar(16) DEFAULT 'RUNNING' NOT NULL,
  expected_count int DEFAULT 0 NOT NULL,
  scanned_count int DEFAULT 0 NOT NULL,
  present_count int DEFAULT 0 NOT NULL,
  misplaced_count int DEFAULT 0 NOT NULL,
  missing_count int DEFAULT 0 NOT NULL,
  extra_count int DEFAULT 0 NOT NULL,
  started_by BIGINT DEFAULT NULL,
  started_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  finished_at datetime DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE ar_inventory_item (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  task_id BIGINT NOT NULL,
  archive_id BIGINT DEFAULT NULL,
  archive_no varchar(64) DEFAULT NULL,
  title varchar(255) DEFAULT NULL,
  expected_box_id BIGINT DEFAULT NULL,
  expected_box_no varchar(64) DEFAULT NULL,
  expected_shelf_code varchar(64) DEFAULT NULL,
  actual_shelf_code varchar(64) DEFAULT NULL,
  result varchar(16) NOT NULL,
  scanned_at datetime DEFAULT NULL,
  operator_id BIGINT DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  PRIMARY KEY (id)
);
