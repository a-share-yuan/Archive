-- 第二轮 · R03 盒位操作（DM8 一次性脚本）
CREATE TABLE ar_box_operation (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id BIGINT NOT NULL,
  box_id BIGINT NOT NULL,
  box_no varchar(64) DEFAULT NULL,
  action varchar(16) NOT NULL,
  from_shelf_id BIGINT DEFAULT NULL,
  from_shelf_code varchar(64) DEFAULT NULL,
  to_shelf_id BIGINT DEFAULT NULL,
  to_shelf_code varchar(64) DEFAULT NULL,
  reason varchar(500) DEFAULT NULL,
  operator_id BIGINT DEFAULT NULL,
  acted_at datetime DEFAULT CURRENT_TIMESTAMP NOT NULL,
  PRIMARY KEY (id)
);
