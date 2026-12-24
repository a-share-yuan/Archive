-- =============================================================================
-- 第二轮功能完善 · R05 密级管理（DM8 一次性脚本）
-- =============================================================================

ALTER TABLE op_archive ADD COLUMN security_level varchar(16) DEFAULT 'INTERNAL' NOT NULL;
ALTER TABLE sys_user ADD COLUMN security_level varchar(16) DEFAULT 'INTERNAL' NOT NULL;

CREATE TABLE ar_security_level_change (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  archive_id BIGINT NOT NULL,
  from_level varchar(16) DEFAULT NULL,
  to_level varchar(16) NOT NULL,
  reason varchar(500) NOT NULL,
  operator_id BIGINT DEFAULT NULL,
  created_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);

CREATE INDEX idx_slc_tenant_archive ON ar_security_level_change (tenant_id, archive_id);
CREATE INDEX idx_slc_tenant_time ON ar_security_level_change (tenant_id, created_at);
