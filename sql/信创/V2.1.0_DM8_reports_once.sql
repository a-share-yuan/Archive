-- 第二轮 · R02 报表与清册（DM8 一次性脚本）
CREATE TABLE ar_report_file (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  report_type varchar(32) NOT NULL,
  report_no varchar(64) NOT NULL,
  title varchar(200) NOT NULL,
  params_json CLOB DEFAULT NULL,
  row_count int DEFAULT 0 NOT NULL,
  file_name varchar(255) DEFAULT NULL,
  file_path varchar(500) DEFAULT NULL,
  file_hash varchar(128) DEFAULT NULL,
  format varchar(16) DEFAULT 'CSV' NOT NULL,
  generated_by BIGINT DEFAULT NULL,
  generated_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  PRIMARY KEY (id)
);
