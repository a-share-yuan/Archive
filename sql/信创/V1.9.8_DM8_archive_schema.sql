-- 达梦 DM8 新库初始化结构
-- 在已创建并授权的目标 schema 中执行；本脚本不复制业务数据和口令哈希。
-- update_time 由应用写入；目标库全文检索使用 LIKE CONCAT 回退，不建立 MySQL 全文索引。

CREATE TABLE ar_archive_appraisal (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  appraisal_no varchar(64) NOT NULL,
  archive_id bigint NOT NULL,
  decision varchar(16) NOT NULL,
  opinion varchar(1000) NOT NULL,
  extend_years int DEFAULT NULL,
  old_destroy_date date NOT NULL,
  new_destroy_date date NOT NULL,
  operator_id bigint NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_archive_appraisal_no UNIQUE (tenant_id,appraisal_no)
);
CREATE INDEX idx_archive_appraisal_archive ON ar_archive_appraisal (tenant_id,archive_id,id);
COMMENT ON TABLE ar_archive_appraisal IS '档案到期价值研判与续存台账';
COMMENT ON COLUMN ar_archive_appraisal.decision IS 'DESTROY销毁/RETAIN续存';

CREATE TABLE ar_archive_box (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  box_no varchar(64) NOT NULL,
  archive_year int DEFAULT NULL,
  archive_type varchar(20) DEFAULT NULL,
  scheme_no varchar(64) DEFAULT NULL,
  shelf_id bigint DEFAULT NULL,
  shelf_code varchar(64) DEFAULT NULL,
  volume_count int DEFAULT '0',
  status varchar(16) NOT NULL DEFAULT 'OPEN',
  sealed_at TIMESTAMP DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_box_no UNIQUE (tenant_id,box_no)
);
CREATE INDEX idx_tenant_shelf ON ar_archive_box (tenant_id,shelf_id);
CREATE INDEX idx_tenant_year_type ON ar_archive_box (tenant_id,archive_year,archive_type);
COMMENT ON TABLE ar_archive_box IS '档案盒表';
COMMENT ON COLUMN ar_archive_box.id IS '主键';
COMMENT ON COLUMN ar_archive_box.tenant_id IS '租户ID【多租户隔离字段】';
COMMENT ON COLUMN ar_archive_box.box_no IS '盒号，租户内唯一';
COMMENT ON COLUMN ar_archive_box.archive_year IS '所属档案年度';
COMMENT ON COLUMN ar_archive_box.archive_type IS '档案类型';
COMMENT ON COLUMN ar_archive_box.scheme_no IS '归档方案编号';
COMMENT ON COLUMN ar_archive_box.shelf_id IS '所属库位ID（指向 ar_shelf.id）';
COMMENT ON COLUMN ar_archive_box.shelf_code IS '冗余货架号（免联表直显）';
COMMENT ON COLUMN ar_archive_box.volume_count IS '卷数';
COMMENT ON COLUMN ar_archive_box.status IS '状态：SEALED已封盒/OPEN在用/DESTROYED已销毁';
COMMENT ON COLUMN ar_archive_box.sealed_at IS '封盒时间';

CREATE TABLE ar_archive_metadata (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  template_id bigint DEFAULT NULL,
  field_code varchar(64) NOT NULL,
  field_name varchar(120) NOT NULL,
  field_type varchar(16) NOT NULL DEFAULT 'text',
  required SMALLINT NOT NULL DEFAULT '0',
  field_value varchar(1000) DEFAULT NULL,
  sort_no int NOT NULL DEFAULT '0',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_archive_metadata_field UNIQUE (tenant_id,archive_id,field_code)
);
CREATE INDEX idx_archive_metadata_archive ON ar_archive_metadata (tenant_id,archive_id,sort_no);
COMMENT ON TABLE ar_archive_metadata IS '档案卷元数据值';

CREATE TABLE ar_archive_no_rule (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  rule_code varchar(64) NOT NULL,
  rule_name varchar(120) NOT NULL,
  biz_type varchar(64) DEFAULT NULL,
  template varchar(300) NOT NULL,
  fond_no varchar(32) NOT NULL DEFAULT '00',
  catalog_no varchar(32) NOT NULL DEFAULT '01',
  enabled SMALLINT NOT NULL DEFAULT '1',
  priority int NOT NULL DEFAULT '0',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_archive_no_rule_code UNIQUE (tenant_id,rule_code)
);
CREATE INDEX idx_archive_no_rule_match ON ar_archive_no_rule (tenant_id,enabled,priority);
COMMENT ON TABLE ar_archive_no_rule IS '档号生成规则';

CREATE TABLE ar_archive_rule (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  biz_type varchar(32) NOT NULL,
  rule_name varchar(100) DEFAULT NULL,
  retention_years int NOT NULL,
  group_rule varchar(32) DEFAULT 'PER_YEAR',
  numbering_rule varchar(100) DEFAULT NULL,
  enabled SMALLINT NOT NULL DEFAULT '1',
  effective_from varchar(10) DEFAULT NULL,
  effective_to varchar(10) DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);
CREATE INDEX idx_tenant_biz_type ON ar_archive_rule (tenant_id,biz_type,enabled);
COMMENT ON TABLE ar_archive_rule IS '归档规则表';
COMMENT ON COLUMN ar_archive_rule.id IS '主键';
COMMENT ON COLUMN ar_archive_rule.tenant_id IS '租户ID【多租户隔离字段】';
COMMENT ON COLUMN ar_archive_rule.biz_type IS '业务类型（BILL/VOUCHER/CONTRACT/REPORT/ALL）';
COMMENT ON COLUMN ar_archive_rule.rule_name IS '规则名称';
COMMENT ON COLUMN ar_archive_rule.retention_years IS '保管年限（会计档案管理办法：原始凭证/账簿 30 年、月/季报 10 年）';
COMMENT ON COLUMN ar_archive_rule.group_rule IS '组卷规则：PER_YEAR按年/PER_MONTH按月/PER_COMPANY按公司';
COMMENT ON COLUMN ar_archive_rule.numbering_rule IS '编号规则模板（占位符 {YEAR}{MONTH}{SEQ}）';
COMMENT ON COLUMN ar_archive_rule.enabled IS '是否启用';
COMMENT ON COLUMN ar_archive_rule.effective_from IS '生效起（YYYY-MM-DD）';
COMMENT ON COLUMN ar_archive_rule.effective_to IS '生效止（YYYY-MM-DD，空＝长期）';

CREATE TABLE ar_archive_search (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  source_type varchar(16) NOT NULL,
  source_id bigint NOT NULL,
  search_text CLOB NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  CONSTRAINT uk_archive_search_source UNIQUE (tenant_id,source_type,source_id,archive_id)
);
CREATE INDEX idx_archive_search_archive ON ar_archive_search (tenant_id,archive_id);

CREATE TABLE ar_audit_log_chain (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  chain_seq bigint NOT NULL,
  event_type varchar(32) NOT NULL,
  hash_algorithm varchar(16) NOT NULL DEFAULT 'SHA256',
  username varchar(64) NOT NULL,
  module varchar(64) NOT NULL,
  oper_type varchar(32) NOT NULL,
  target varchar(512) DEFAULT NULL,
  description varchar(1024) DEFAULT NULL,
  ip varchar(64) DEFAULT NULL,
  success SMALLINT NOT NULL DEFAULT '1',
  error_message varchar(1024) DEFAULT NULL,
  prev_hash char(64) NOT NULL,
  row_hash char(64) NOT NULL,
  signature char(64) NOT NULL,
  create_time TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_audit_chain_seq UNIQUE (tenant_id,chain_seq)
);
CREATE INDEX idx_audit_chain_time ON ar_audit_log_chain (tenant_id,create_time,id);
CREATE INDEX idx_audit_chain_user ON ar_audit_log_chain (tenant_id,username,create_time);
COMMENT ON TABLE ar_audit_log_chain IS '追加式操作审计哈希链';
COMMENT ON COLUMN ar_audit_log_chain.chain_seq IS '租户内序号，0为创世锚点';
COMMENT ON COLUMN ar_audit_log_chain.event_type IS 'GENESIS/OPERATION';
COMMENT ON COLUMN ar_audit_log_chain.hash_algorithm IS 'SHA256/SM3';
COMMENT ON COLUMN ar_audit_log_chain.signature IS 'HMAC-SHA256';

CREATE TABLE ar_boxing (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  box_id bigint DEFAULT NULL,
  action varchar(16) NOT NULL,
  shelf_code varchar(64) DEFAULT NULL,
  from_box_id bigint DEFAULT NULL,
  operator_id bigint DEFAULT NULL,
  acted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  remark varchar(500) DEFAULT NULL,
  PRIMARY KEY (id)
);
CREATE INDEX idx_tenant_archive ON ar_boxing (tenant_id,archive_id);
CREATE INDEX idx_tenant_box ON ar_boxing (tenant_id,box_id);
COMMENT ON TABLE ar_boxing IS '档案装箱入柜动作台账';
COMMENT ON COLUMN ar_boxing.action IS 'BIND装盒/UNBIND出盒/SEAL封盒/SHELF入柜';

CREATE TABLE ar_destroy_supervision (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  destroy_id bigint NOT NULL,
  supervisor_ids CLOB NOT NULL,
  supervision_opinion varchar(500) DEFAULT NULL,
  destroy_method varchar(64) DEFAULT NULL,
  destroy_location varchar(200) DEFAULT NULL,
  planned_count int DEFAULT NULL,
  actual_count int DEFAULT NULL,
  receipt_no varchar(64) DEFAULT NULL,
  receipt_file_id bigint DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);
CREATE INDEX idx_tenant_destroy ON ar_destroy_supervision (tenant_id,destroy_id);
COMMENT ON TABLE ar_destroy_supervision IS '销毁监销回执';
COMMENT ON COLUMN ar_destroy_supervision.destroy_id IS 'archive_destroy_approval.id';
COMMENT ON COLUMN ar_destroy_supervision.supervisor_ids IS '监销人ID列表';
COMMENT ON COLUMN ar_destroy_supervision.destroy_method IS '销毁方式:SHRED焚烧/PULP化浆/ERASE擦除';
COMMENT ON COLUMN ar_destroy_supervision.planned_count IS '应销毁件数';
COMMENT ON COLUMN ar_destroy_supervision.actual_count IS '实销件数';
COMMENT ON COLUMN ar_destroy_supervision.receipt_no IS '销毁回执号';
COMMENT ON COLUMN ar_destroy_supervision.receipt_file_id IS '回执扫描件/电子件文件ID';

CREATE TABLE ar_einvoice (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  invoice_no varchar(32) NOT NULL,
  invoice_code varchar(32) DEFAULT NULL,
  invoice_date date DEFAULT NULL,
  invoice_type varchar(32) DEFAULT NULL,
  seller_name varchar(200) DEFAULT NULL,
  seller_tax_no varchar(32) DEFAULT NULL,
  buyer_name varchar(200) DEFAULT NULL,
  buyer_tax_no varchar(32) DEFAULT NULL,
  amount_excl_tax decimal(18,2) DEFAULT NULL,
  tax_amount decimal(18,2) DEFAULT NULL,
  amount_incl_tax decimal(18,2) DEFAULT NULL,
  total_amount decimal(18,2) DEFAULT NULL,
  check_code varchar(64) DEFAULT NULL,
  invoice_file_id varchar(128) DEFAULT NULL,
  content_hash varchar(64) DEFAULT NULL,
  voucher_no varchar(64) DEFAULT NULL,
  voucher_id bigint DEFAULT NULL,
  archive_id bigint DEFAULT NULL,
  submission_id bigint DEFAULT NULL,
  channel_code varchar(64) DEFAULT NULL,
  raw_xml CLOB,
  parse_status varchar(16) NOT NULL DEFAULT 'PARSED',
  parse_message varchar(500) DEFAULT NULL,
  dedup_status varchar(16) NOT NULL DEFAULT 'NORMAL',
  dedup_hit_id bigint DEFAULT NULL,
  dedup_message varchar(512) DEFAULT NULL,
  dedup_checked_at TIMESTAMP DEFAULT NULL,
  reconcile_status varchar(16) NOT NULL DEFAULT 'UNCHECKED',
  reconcile_checked_at TIMESTAMP DEFAULT NULL,
  created_by bigint DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_invoice UNIQUE (tenant_id,invoice_no,del_flag)
);
CREATE INDEX idx_tenant_voucher ON ar_einvoice (tenant_id,voucher_no);
CREATE INDEX idx_tenant_archive ON ar_einvoice (tenant_id,archive_id);
CREATE INDEX idx_tenant_created ON ar_einvoice (tenant_id,created_at);
CREATE INDEX idx_einv_dedup ON ar_einvoice (tenant_id,dedup_status);
CREATE INDEX idx_einv_ticket ON ar_einvoice (tenant_id,invoice_code,invoice_no,amount_incl_tax);
COMMENT ON TABLE ar_einvoice IS '数电票结构化要素（电子凭证会计数据标准）';
COMMENT ON COLUMN ar_einvoice.id IS '主键';
COMMENT ON COLUMN ar_einvoice.tenant_id IS '租户ID【多租户隔离字段】';
COMMENT ON COLUMN ar_einvoice.invoice_no IS '发票号码（数电票20位）';
COMMENT ON COLUMN ar_einvoice.invoice_code IS '发票代码（数电票可空）';
COMMENT ON COLUMN ar_einvoice.invoice_date IS '开票日期';
COMMENT ON COLUMN ar_einvoice.invoice_type IS '发票类型：DIGITAL_INVOICE 等';
COMMENT ON COLUMN ar_einvoice.seller_name IS '销售方名称';
COMMENT ON COLUMN ar_einvoice.seller_tax_no IS '销售方纳税人识别号';
COMMENT ON COLUMN ar_einvoice.buyer_name IS '购买方名称';
COMMENT ON COLUMN ar_einvoice.buyer_tax_no IS '购买方纳税人识别号';
COMMENT ON COLUMN ar_einvoice.amount_excl_tax IS '合计金额（不含税）';
COMMENT ON COLUMN ar_einvoice.tax_amount IS '合计税额';
COMMENT ON COLUMN ar_einvoice.amount_incl_tax IS '价税合计';
COMMENT ON COLUMN ar_einvoice.total_amount IS '小写金额（兼容标准不同字段名）';
COMMENT ON COLUMN ar_einvoice.check_code IS '校验码';
COMMENT ON COLUMN ar_einvoice.invoice_file_id IS 'XML原文件ID（本地/来源系统）';
COMMENT ON COLUMN ar_einvoice.content_hash IS 'XML内容哈希（SHA-256）';
COMMENT ON COLUMN ar_einvoice.voucher_no IS '关联凭证号（穿透入口）';
COMMENT ON COLUMN ar_einvoice.voucher_id IS '关联凭证ID';
COMMENT ON COLUMN ar_einvoice.archive_id IS '关联档案卷ID';
COMMENT ON COLUMN ar_einvoice.submission_id IS '来源提交单ID';
COMMENT ON COLUMN ar_einvoice.channel_code IS '入站通道编码';
COMMENT ON COLUMN ar_einvoice.raw_xml IS '原始XML（保留审计证据，控制长度）';
COMMENT ON COLUMN ar_einvoice.parse_status IS '解析状态：PARSED/FAILED';
COMMENT ON COLUMN ar_einvoice.parse_message IS '解析说明/失败原因';
COMMENT ON COLUMN ar_einvoice.created_by IS '上传人';
COMMENT ON COLUMN ar_einvoice.created_at IS '归档时间';

CREATE TABLE ar_evidence_download (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  package_id bigint DEFAULT NULL,
  package_no varchar(64) NOT NULL,
  operator varchar(64) DEFAULT NULL,
  operator_name varchar(64) DEFAULT NULL,
  purpose varchar(200) DEFAULT NULL,
  client_ip varchar(64) DEFAULT NULL,
  user_agent varchar(300) DEFAULT NULL,
  file_count int DEFAULT NULL,
  download_time TIMESTAMP NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);
CREATE INDEX idx_ed_tenant_pkg ON ar_evidence_download (tenant_id,package_no);
CREATE INDEX idx_ed_time ON ar_evidence_download (download_time);
COMMENT ON TABLE ar_evidence_download IS '取证包下载留痕';
COMMENT ON COLUMN ar_evidence_download.id IS '主键';
COMMENT ON COLUMN ar_evidence_download.tenant_id IS '租户ID';
COMMENT ON COLUMN ar_evidence_download.package_id IS '取证包ID（ar_evidence_package.id）';
COMMENT ON COLUMN ar_evidence_download.package_no IS '取证包编号';
COMMENT ON COLUMN ar_evidence_download.operator IS '下载人（账号）';
COMMENT ON COLUMN ar_evidence_download.operator_name IS '下载人姓名';
COMMENT ON COLUMN ar_evidence_download.purpose IS '调阅用途（审计/税务/内控等）';
COMMENT ON COLUMN ar_evidence_download.client_ip IS '客户端IP';
COMMENT ON COLUMN ar_evidence_download.user_agent IS '客户端标识';
COMMENT ON COLUMN ar_evidence_download.file_count IS '包内文件数';
COMMENT ON COLUMN ar_evidence_download.download_time IS '下载时间';

CREATE TABLE ar_evidence_package (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  package_no varchar(64) NOT NULL,
  package_name varchar(200) DEFAULT NULL,
  scope_json CLOB,
  item_count int DEFAULT '0',
  file_count int DEFAULT '0',
  file_path varchar(500) DEFAULT NULL,
  build_status varchar(16) NOT NULL DEFAULT 'GENERATING',
  print_status varchar(16) NOT NULL DEFAULT 'PENDING',
  created_by bigint DEFAULT NULL,
  created_at TIMESTAMP DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_package_no UNIQUE (tenant_id,package_no)
);
CREATE INDEX idx_tenant_created ON ar_evidence_package (tenant_id,created_at);
COMMENT ON TABLE ar_evidence_package IS '取证包表';
COMMENT ON COLUMN ar_evidence_package.id IS '主键';
COMMENT ON COLUMN ar_evidence_package.tenant_id IS '租户ID【多租户隔离字段】';
COMMENT ON COLUMN ar_evidence_package.package_no IS '取证包编号';
COMMENT ON COLUMN ar_evidence_package.package_name IS '取证包名称';
COMMENT ON COLUMN ar_evidence_package.scope_json IS '范围条件JSON（凭证ID集合/期间/类型）';
COMMENT ON COLUMN ar_evidence_package.item_count IS '件数';
COMMENT ON COLUMN ar_evidence_package.file_count IS '文件总数';
COMMENT ON COLUMN ar_evidence_package.file_path IS '打包产物路径';
COMMENT ON COLUMN ar_evidence_package.build_status IS '生成状态：GENERATING/READY/FAILED';
COMMENT ON COLUMN ar_evidence_package.print_status IS '打印状态：PENDING/PRINTED';
COMMENT ON COLUMN ar_evidence_package.created_by IS '生成人';
COMMENT ON COLUMN ar_evidence_package.created_at IS '生成时间';

CREATE TABLE ar_fascicle (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  fascicle_no varchar(64) NOT NULL,
  fascicle_type varchar(24) NOT NULL DEFAULT 'ARCHIVE',
  seq_no int NOT NULL DEFAULT '1',
  item_count int NOT NULL DEFAULT '0',
  page_from int DEFAULT NULL,
  page_to int DEFAULT NULL,
  total_pages int DEFAULT NULL,
  cover_printed_at TIMESTAMP DEFAULT NULL,
  list_printed_at TIMESTAMP DEFAULT NULL,
  sealed SMALLINT NOT NULL DEFAULT '0',
  remark varchar(500) DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_fascicle_no UNIQUE (tenant_id,fascicle_no)
);
CREATE INDEX idx_tenant_archive ON ar_fascicle (tenant_id,archive_id);
COMMENT ON TABLE ar_fascicle IS '档案分册';
COMMENT ON COLUMN ar_fascicle.archive_id IS '所属档案卷';
COMMENT ON COLUMN ar_fascicle.fascicle_no IS '分册号(租户内唯一)';
COMMENT ON COLUMN ar_fascicle.fascicle_type IS 'ARCHIVE档案分册/INVOICE发票分册';
COMMENT ON COLUMN ar_fascicle.seq_no IS '册序号';
COMMENT ON COLUMN ar_fascicle.item_count IS '册内件数';
COMMENT ON COLUMN ar_fascicle.page_from IS '起页';
COMMENT ON COLUMN ar_fascicle.page_to IS '止页';
COMMENT ON COLUMN ar_fascicle.cover_printed_at IS '封面打印时间';
COMMENT ON COLUMN ar_fascicle.list_printed_at IS '清单打印时间';
COMMENT ON COLUMN ar_fascicle.sealed IS '是否已装订封册';

CREATE TABLE ar_four_nature_check (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  archive_no varchar(64) DEFAULT NULL,
  check_no varchar(64) NOT NULL,
  check_time TIMESTAMP NOT NULL,
  operator varchar(64) DEFAULT NULL,
  authenticity_status varchar(16) NOT NULL DEFAULT 'PENDING',
  authenticity_detail varchar(1000) DEFAULT NULL,
  integrity_status varchar(16) NOT NULL DEFAULT 'PENDING',
  integrity_detail varchar(1000) DEFAULT NULL,
  usability_status varchar(16) NOT NULL DEFAULT 'PENDING',
  usability_detail varchar(1000) DEFAULT NULL,
  security_status varchar(16) NOT NULL DEFAULT 'PENDING',
  security_detail varchar(1000) DEFAULT NULL,
  overall_status varchar(16) NOT NULL DEFAULT 'PENDING',
  score int DEFAULT NULL,
  report_path varchar(500) DEFAULT NULL,
  trigger_source varchar(32) DEFAULT 'MANUAL',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT NULL,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);
CREATE INDEX idx_fnc_tenant_archive ON ar_four_nature_check (tenant_id,archive_id);
CREATE INDEX idx_fnc_check_no ON ar_four_nature_check (check_no);
COMMENT ON TABLE ar_four_nature_check IS '档案四性检测记录';
COMMENT ON COLUMN ar_four_nature_check.id IS '主键';
COMMENT ON COLUMN ar_four_nature_check.tenant_id IS '租户ID';
COMMENT ON COLUMN ar_four_nature_check.archive_id IS '档案卷ID（op_archive.id）';
COMMENT ON COLUMN ar_four_nature_check.archive_no IS '档案编号（冗余，便于列表展示）';
COMMENT ON COLUMN ar_four_nature_check.check_no IS '检测批次号（FN+yyyyMMddHHmmss+序号）';
COMMENT ON COLUMN ar_four_nature_check.check_time IS '检测时间';
COMMENT ON COLUMN ar_four_nature_check.operator IS '检测人';
COMMENT ON COLUMN ar_four_nature_check.authenticity_status IS '真实性：PASS/WARN/FAIL';
COMMENT ON COLUMN ar_four_nature_check.authenticity_detail IS '真实性判定依据';
COMMENT ON COLUMN ar_four_nature_check.integrity_status IS '完整性：PASS/WARN/FAIL';
COMMENT ON COLUMN ar_four_nature_check.integrity_detail IS '完整性判定依据';
COMMENT ON COLUMN ar_four_nature_check.usability_status IS '可用性：PASS/WARN/FAIL';
COMMENT ON COLUMN ar_four_nature_check.usability_detail IS '可用性判定依据';
COMMENT ON COLUMN ar_four_nature_check.security_status IS '安全性：PASS/WARN/FAIL';
COMMENT ON COLUMN ar_four_nature_check.security_detail IS '安全性判定依据';
COMMENT ON COLUMN ar_four_nature_check.overall_status IS '总判定：PASS/WARN/FAIL';
COMMENT ON COLUMN ar_four_nature_check.score IS '得分（百分制，四维加权）';
COMMENT ON COLUMN ar_four_nature_check.report_path IS '检测报告文件路径（HTML）';
COMMENT ON COLUMN ar_four_nature_check.trigger_source IS '触发来源：MANUAL/ARCHIVE_GATE';

CREATE TABLE ar_handover (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  handover_no varchar(64) NOT NULL,
  archive_id bigint NOT NULL,
  access_log_id bigint DEFAULT NULL,
  action varchar(16) NOT NULL,
  box_id bigint DEFAULT NULL,
  shelf_code varchar(64) DEFAULT NULL,
  from_party varchar(200) DEFAULT NULL,
  to_party varchar(200) DEFAULT NULL,
  custodian_id bigint DEFAULT NULL,
  item_list CLOB DEFAULT NULL,
  due_at TIMESTAMP DEFAULT NULL,
  actual_at TIMESTAMP DEFAULT NULL,
  condition_check varchar(32) DEFAULT NULL,
  receipt_file_id bigint DEFAULT NULL,
  status varchar(24) NOT NULL DEFAULT 'PENDING',
  operator_id bigint DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_handover_no UNIQUE (tenant_id,handover_no)
);
CREATE INDEX idx_tenant_archive ON ar_handover (tenant_id,archive_id);
CREATE INDEX idx_tenant_due ON ar_handover (tenant_id,status,due_at);
COMMENT ON TABLE ar_handover IS '实物档案交接台账(借阅/归还/转移)';
COMMENT ON COLUMN ar_handover.handover_no IS '交接单号';
COMMENT ON COLUMN ar_handover.access_log_id IS '关联调阅申请';
COMMENT ON COLUMN ar_handover.action IS 'BORROW借出/RETURN归还/TRANSFER转移';
COMMENT ON COLUMN ar_handover.box_id IS '涉及档案盒';
COMMENT ON COLUMN ar_handover.shelf_code IS '交接时货架号快照';
COMMENT ON COLUMN ar_handover.from_party IS '交出方(部门/公司)';
COMMENT ON COLUMN ar_handover.to_party IS '接收方';
COMMENT ON COLUMN ar_handover.custodian_id IS '保管人(借出时=领用人,归还时=接收档案员)';
COMMENT ON COLUMN ar_handover.item_list IS '交接件清单';
COMMENT ON COLUMN ar_handover.due_at IS '应还时间';
COMMENT ON COLUMN ar_handover.actual_at IS '实际交接时间';
COMMENT ON COLUMN ar_handover.condition_check IS '归还状况:INTACT完好/DAMAGED破损/MISSING缺失';
COMMENT ON COLUMN ar_handover.receipt_file_id IS '交接回执文件ID';
COMMENT ON COLUMN ar_handover.status IS 'PENDING/APPROVED/COMPLETED/OVERDUE/CANCELLED';
COMMENT ON COLUMN ar_handover.operator_id IS '经办人';

CREATE TABLE ar_inbound_channel (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  channel_code varchar(64) NOT NULL,
  channel_name varchar(200) DEFAULT NULL,
  secret_hash varchar(128) NOT NULL,
  allowed_source_types varchar(500) DEFAULT NULL,
  enabled SMALLINT NOT NULL DEFAULT '1',
  max_skew_seconds int NOT NULL DEFAULT '300',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_channel UNIQUE (tenant_id,channel_code)
);
COMMENT ON TABLE ar_inbound_channel IS '外部系统推送通道';
COMMENT ON COLUMN ar_inbound_channel.tenant_id IS '通道归属租户(tenantId由此决定,不信请求头)';
COMMENT ON COLUMN ar_inbound_channel.channel_code IS '通道编码';
COMMENT ON COLUMN ar_inbound_channel.secret_hash IS '密钥SHA-256(首次下发明文后不可回读)';
COMMENT ON COLUMN ar_inbound_channel.allowed_source_types IS '允许的source_type逗号串,空=不限';

CREATE TABLE ar_metadata_template (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  template_code varchar(64) NOT NULL,
  template_name varchar(120) NOT NULL,
  biz_type varchar(64) DEFAULT NULL,
  fields_json CLOB,
  enabled SMALLINT NOT NULL DEFAULT '1',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_metadata_template_code UNIQUE (tenant_id,template_code)
);
CREATE INDEX idx_metadata_template_biz ON ar_metadata_template (tenant_id,biz_type,enabled);
COMMENT ON TABLE ar_metadata_template IS '档案元数据模板';

CREATE TABLE ar_notice (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  user_id bigint NOT NULL,
  notice_type varchar(32) NOT NULL,
  biz_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  title varchar(200) NOT NULL,
  content varchar(1000) NOT NULL,
  route varchar(500) NOT NULL,
  dedup_key varchar(160) NOT NULL,
  read_at TIMESTAMP DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_archive_notice_dedup UNIQUE (tenant_id,user_id,dedup_key)
);
CREATE INDEX idx_archive_notice_user ON ar_notice (tenant_id,user_id,read_at,id);
COMMENT ON TABLE ar_notice IS '档案站内信与借阅提醒';
COMMENT ON COLUMN ar_notice.notice_type IS 'BORROW_DUE_SOON临期/BORROW_OVERDUE逾期';
COMMENT ON COLUMN ar_notice.biz_id IS '业务单据ID（借阅交接单）';

CREATE TABLE ar_policy_check (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint DEFAULT NULL,
  submission_id bigint DEFAULT NULL,
  rule_code varchar(64) NOT NULL,
  matched SMALLINT NOT NULL DEFAULT '0',
  evidence_json CLOB DEFAULT NULL,
  check_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);
CREATE INDEX idx_tenant_archive ON ar_policy_check (tenant_id,archive_id);
CREATE INDEX idx_tenant_sub ON ar_policy_check (tenant_id,submission_id);
COMMENT ON TABLE ar_policy_check IS '79号令政策判定留痕';
COMMENT ON COLUMN ar_policy_check.rule_code IS 'PRE_2014/FULL_YEAR/ELECTRONIC_ART8/ELECTRONIC_ART9';
COMMENT ON COLUMN ar_policy_check.evidence_json IS '判定依据(年度/条件命中/原文条款)';

CREATE TABLE ar_print_job (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  print_no varchar(64) NOT NULL,
  print_type varchar(32) NOT NULL,
  archive_id bigint NOT NULL,
  fascicle_id bigint DEFAULT NULL,
  submission_id bigint DEFAULT NULL,
  template_code varchar(64) DEFAULT NULL,
  copies int NOT NULL DEFAULT '1',
  content_json CLOB DEFAULT NULL,
  printed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  operator_id bigint DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_print_no UNIQUE (tenant_id,print_no)
);
CREATE INDEX idx_tenant_archive ON ar_print_job (tenant_id,archive_id);
CREATE INDEX idx_tenant_type ON ar_print_job (tenant_id,print_type);
COMMENT ON TABLE ar_print_job IS '档案打印留痕';
COMMENT ON COLUMN ar_print_job.print_no IS '打印批次号';
COMMENT ON COLUMN ar_print_job.print_type IS 'BILL_COVER报账单封面/VOUCHER凭证/ARCHIVE_COVER归档封面/FASCICLE_LIST分册清单/INVOICE_LIST发票清单';
COMMENT ON COLUMN ar_print_job.content_json IS '套打数据快照';

CREATE TABLE ar_shelf (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  shelf_code varchar(64) NOT NULL,
  area_name varchar(100) DEFAULT NULL,
  row_no int DEFAULT NULL,
  col_no int DEFAULT NULL,
  layer_no int DEFAULT NULL,
  capacity int DEFAULT NULL,
  used_count int DEFAULT '0',
  status varchar(16) NOT NULL DEFAULT 'NORMAL',
  remark varchar(500) DEFAULT NULL,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_shelf_code UNIQUE (tenant_id,shelf_code)
);
CREATE INDEX idx_tenant_area ON ar_shelf (tenant_id,area_name);
COMMENT ON TABLE ar_shelf IS '档案库位/货架表';
COMMENT ON COLUMN ar_shelf.id IS '主键';
COMMENT ON COLUMN ar_shelf.tenant_id IS '租户ID【多租户隔离字段】';
COMMENT ON COLUMN ar_shelf.shelf_code IS '库位编号（货架号），租户内唯一，如 A-03-02-15';
COMMENT ON COLUMN ar_shelf.area_name IS '库房/区域名称';
COMMENT ON COLUMN ar_shelf.row_no IS '排';
COMMENT ON COLUMN ar_shelf.col_no IS '列';
COMMENT ON COLUMN ar_shelf.layer_no IS '层';
COMMENT ON COLUMN ar_shelf.capacity IS '容量（可放档案盒数）';
COMMENT ON COLUMN ar_shelf.used_count IS '已占用盒数';
COMMENT ON COLUMN ar_shelf.status IS '状态：NORMAL正常/DISABLED停用';

CREATE TABLE ar_standard_voucher (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  voucher_kind varchar(32) NOT NULL,
  voucher_unique_no varchar(160) NOT NULL,
  accounting_voucher_no varchar(64) DEFAULT NULL,
  voucher_no varchar(64) DEFAULT NULL,
  voucher_id bigint DEFAULT NULL,
  issue_date date DEFAULT NULL,
  amount decimal(18,2) DEFAULT NULL,
  tax_amount decimal(18,2) DEFAULT NULL,
  currency varchar(8) DEFAULT NULL,
  seller_name varchar(200) DEFAULT NULL,
  seller_tin varchar(32) DEFAULT NULL,
  buyer_name varchar(200) DEFAULT NULL,
  buyer_tin varchar(32) DEFAULT NULL,
  source_file_id varchar(128) DEFAULT NULL,
  content_hash varchar(64) NOT NULL,
  archive_id bigint DEFAULT NULL,
  submission_id bigint DEFAULT NULL,
  channel_code varchar(64) DEFAULT NULL,
  raw_xml CLOB NOT NULL,
  parse_status varchar(16) NOT NULL DEFAULT 'PARSED',
  parse_message varchar(500) DEFAULT NULL,
  verify_status varchar(16) NOT NULL DEFAULT 'WARN',
  verify_message varchar(500) DEFAULT NULL,
  dedup_status varchar(16) NOT NULL DEFAULT 'NORMAL',
  dedup_hit_id bigint DEFAULT NULL,
  dedup_message varchar(512) DEFAULT NULL,
  dedup_checked_at TIMESTAMP DEFAULT NULL,
  reconcile_status varchar(16) NOT NULL DEFAULT 'UNCHECKED',
  reconcile_checked_at TIMESTAMP DEFAULT NULL,
  created_by bigint DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_kind_voucher UNIQUE (tenant_id,voucher_kind,voucher_unique_no)
);
CREATE INDEX idx_tenant_voucher_no ON ar_standard_voucher (tenant_id,voucher_no);
CREATE INDEX idx_tenant_voucher_id ON ar_standard_voucher (tenant_id,voucher_id);
CREATE INDEX idx_tenant_created ON ar_standard_voucher (tenant_id,created_at);
CREATE INDEX idx_sv_dedup ON ar_standard_voucher (tenant_id,dedup_status);
CREATE INDEX idx_sv_ticket ON ar_standard_voucher (tenant_id,voucher_kind,seller_tin,amount);
COMMENT ON TABLE ar_standard_voucher IS '电子凭证会计数据标准结构化台账';
COMMENT ON COLUMN ar_standard_voucher.voucher_kind IS '电子凭证品类';
COMMENT ON COLUMN ar_standard_voucher.voucher_unique_no IS '品类内唯一编号或稳定组合键';
COMMENT ON COLUMN ar_standard_voucher.voucher_no IS '关联会计凭证号';
COMMENT ON COLUMN ar_standard_voucher.content_hash IS '原始内容SHA-256';
COMMENT ON COLUMN ar_standard_voucher.raw_xml IS '原始XML全文';

CREATE TABLE ar_submission (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  submission_no varchar(64) NOT NULL,
  source_type varchar(32) NOT NULL,
  external_key varchar(128) DEFAULT NULL,
  channel_code varchar(64) DEFAULT NULL,
  biz_type varchar(32) DEFAULT NULL,
  biz_id bigint DEFAULT NULL,
  biz_no varchar(128) DEFAULT NULL,
  title varchar(300) DEFAULT NULL,
  archive_year int DEFAULT NULL,
  retention_years int DEFAULT NULL,
  carrier_type varchar(16) NOT NULL DEFAULT 'PAPER',
  file_manifest CLOB DEFAULT NULL,
  policy_mode varchar(24) DEFAULT NULL,
  policy_checked_at TIMESTAMP DEFAULT NULL,
  status varchar(24) NOT NULL DEFAULT 'RECEIVED',
  lifecycle_stage varchar(24) DEFAULT NULL,
  archive_id bigint DEFAULT NULL,
  return_reason varchar(500) DEFAULT NULL,
  returned_at TIMESTAMP DEFAULT NULL,
  returned_by bigint DEFAULT NULL,
  submitter_id bigint DEFAULT NULL,
  submitted_at TIMESTAMP DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_sub_no UNIQUE (tenant_id,submission_no),
  CONSTRAINT uk_tenant_src_ext UNIQUE (tenant_id,source_type,external_key)
);
CREATE INDEX idx_tenant_status ON ar_submission (tenant_id,status,del_flag);
CREATE INDEX idx_tenant_archive ON ar_submission (tenant_id,archive_id);
COMMENT ON TABLE ar_submission IS '统一提交单(FM1-1~FM1-6+外部推送)';
COMMENT ON COLUMN ar_submission.tenant_id IS '租户ID';
COMMENT ON COLUMN ar_submission.submission_no IS '提交单号';
COMMENT ON COLUMN ar_submission.source_type IS '来源:FM1_1报账单/FM1_2 AP发票/FM1_3手工凭证/FM1_4非凭证单据/FM1_5合同/FM1_6 AP付款单/INBOUND外部推送';
COMMENT ON COLUMN ar_submission.external_key IS '外部系统业务幂等键(source_type+external_key唯一)';
COMMENT ON COLUMN ar_submission.channel_code IS '外部推送通道编码';
COMMENT ON COLUMN ar_submission.biz_type IS '业务类型';
COMMENT ON COLUMN ar_submission.biz_id IS '业务主键';
COMMENT ON COLUMN ar_submission.biz_no IS '业务单号';
COMMENT ON COLUMN ar_submission.title IS '标题';
COMMENT ON COLUMN ar_submission.archive_year IS '档案年度';
COMMENT ON COLUMN ar_submission.retention_years IS '保管年限';
COMMENT ON COLUMN ar_submission.carrier_type IS '载体:PAPER/ELECTRONIC';
COMMENT ON COLUMN ar_submission.file_manifest IS '文件清单(JSON数组:fileId/name/hash/size)';
COMMENT ON COLUMN ar_submission.policy_mode IS '政策判定结果(ArchivePolicyService写入)';
COMMENT ON COLUMN ar_submission.status IS 'RECEIVED/CHECKED/CONVERTED/RETURNED/REJECTED';
COMMENT ON COLUMN ar_submission.lifecycle_stage IS '转成档案后回写的生命周期阶段';
COMMENT ON COLUMN ar_submission.archive_id IS '转换生成的档案卷ID';
COMMENT ON COLUMN ar_submission.return_reason IS 'FM3-1退回原因';
COMMENT ON COLUMN ar_submission.submitter_id IS '提交人';

CREATE TABLE ar_submission_file (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  submission_id bigint NOT NULL,
  file_name varchar(256) NOT NULL,
  stored_name varchar(128) NOT NULL,
  file_size bigint DEFAULT NULL,
  content_hash varchar(64) DEFAULT NULL,
  created_by bigint DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);
CREATE INDEX idx_tenant_submission ON ar_submission_file (tenant_id,submission_id,del_flag);
COMMENT ON TABLE ar_submission_file IS '提交单附件';
COMMENT ON COLUMN ar_submission_file.id IS '主键';
COMMENT ON COLUMN ar_submission_file.tenant_id IS '租户ID';
COMMENT ON COLUMN ar_submission_file.submission_id IS '提交单ID';
COMMENT ON COLUMN ar_submission_file.file_name IS '原始文件名';
COMMENT ON COLUMN ar_submission_file.stored_name IS '存储文件名（随机的单段文件名）';
COMMENT ON COLUMN ar_submission_file.file_size IS '文件大小（字节）';
COMMENT ON COLUMN ar_submission_file.content_hash IS '内容哈希（SHA-256）';
COMMENT ON COLUMN ar_submission_file.created_by IS '上传人';
COMMENT ON COLUMN ar_submission_file.created_at IS '上传时间';
COMMENT ON COLUMN ar_submission_file.del_flag IS '删除标记';

CREATE TABLE archive_access_log (
  id BIGINT IDENTITY(1,1) NOT NULL,
  access_no varchar(32) DEFAULT NULL,
  tenant_id bigint DEFAULT NULL,
  archive_id bigint NOT NULL,
  access_type varchar(16) NOT NULL,
  access_medium varchar(16) NOT NULL DEFAULT 'ELECTRONIC',
  handover_id bigint DEFAULT NULL,
  access_reason varchar(256) NOT NULL,
  requester_id bigint NOT NULL,
  approver_id bigint DEFAULT NULL,
  approval_status varchar(16) NOT NULL DEFAULT 'PENDING',
  approval_remark varchar(256) DEFAULT NULL,
  approved_at TIMESTAMP DEFAULT NULL,
  accessed_at TIMESTAMP DEFAULT NULL,
  ip_address varchar(64) DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT uk_archive_access_no UNIQUE (access_no)
);
CREATE INDEX idx_archive_id ON archive_access_log (archive_id);
CREATE INDEX idx_requester_id ON archive_access_log (requester_id);
CREATE INDEX idx_approval_status ON archive_access_log (approval_status);
CREATE INDEX idx_created_at ON archive_access_log (created_at);
CREATE INDEX idx_tal_tenant_status_ct ON archive_access_log (tenant_id,approval_status,created_at,id);
COMMENT ON TABLE archive_access_log IS '档案调阅记录表';
COMMENT ON COLUMN archive_access_log.id IS '主键ID';
COMMENT ON COLUMN archive_access_log.access_no IS '调阅申请单号（JY+yyyyMMdd+流水）';
COMMENT ON COLUMN archive_access_log.tenant_id IS '租户ID';
COMMENT ON COLUMN archive_access_log.archive_id IS '档案ID';
COMMENT ON COLUMN archive_access_log.access_type IS '访问类型：VIEW/DOWNLOAD/PRINT';
COMMENT ON COLUMN archive_access_log.access_medium IS '查阅介质:ELECTRONIC电子/PHYSICAL实物';
COMMENT ON COLUMN archive_access_log.handover_id IS '实物交接单ID(ar_handover.id)';
COMMENT ON COLUMN archive_access_log.access_reason IS '调阅原因';
COMMENT ON COLUMN archive_access_log.requester_id IS '申请人ID';
COMMENT ON COLUMN archive_access_log.approver_id IS '审批人ID';
COMMENT ON COLUMN archive_access_log.approval_status IS '审批状态：PENDING/APPROVED/REJECTED';
COMMENT ON COLUMN archive_access_log.approved_at IS '审批时间';
COMMENT ON COLUMN archive_access_log.accessed_at IS '实际调阅时间';
COMMENT ON COLUMN archive_access_log.ip_address IS 'IP地址';
COMMENT ON COLUMN archive_access_log.created_at IS '创建时间';

CREATE TABLE archive_attachment (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint DEFAULT NULL,
  archive_id bigint NOT NULL,
  item_id bigint DEFAULT NULL,
  attach_level varchar(16) NOT NULL DEFAULT 'VOLUME',
  sort_no int NOT NULL DEFAULT '0',
  doc_role varchar(32) DEFAULT NULL,
  file_type varchar(32) NOT NULL,
  file_name varchar(256) NOT NULL,
  file_url varchar(512) NOT NULL,
  file_size bigint NOT NULL,
  page_from int DEFAULT NULL,
  page_count int DEFAULT NULL,
  content_hash varchar(128) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);
CREATE INDEX idx_archive_id ON archive_attachment (archive_id);
CREATE INDEX idx_file_type ON archive_attachment (file_type);
CREATE INDEX idx_item_id ON archive_attachment (item_id);
COMMENT ON TABLE archive_attachment IS '档案附件表';
COMMENT ON COLUMN archive_attachment.id IS '主键ID';
COMMENT ON COLUMN archive_attachment.tenant_id IS '租户ID';
COMMENT ON COLUMN archive_attachment.archive_id IS '档案ID';
COMMENT ON COLUMN archive_attachment.item_id IS '所属卷内件 op_archive_item.id；NULL=卷级附件';
COMMENT ON COLUMN archive_attachment.attach_level IS '挂接层级：ITEM=件级 / VOLUME=卷级';
COMMENT ON COLUMN archive_attachment.sort_no IS '件内顺序号（正文在前、附件在后）';
COMMENT ON COLUMN archive_attachment.doc_role IS '件内角色：VOUCHER/EXPENSE/INVOICE/CONTRACT/OTHER';
COMMENT ON COLUMN archive_attachment.file_type IS '文件类型：PDF/IMAGE/DOC';
COMMENT ON COLUMN archive_attachment.file_name IS '文件名';
COMMENT ON COLUMN archive_attachment.file_url IS '存储路径';
COMMENT ON COLUMN archive_attachment.file_size IS '文件大小（字节）';
COMMENT ON COLUMN archive_attachment.page_from IS '该附件在件内的起始页';
COMMENT ON COLUMN archive_attachment.page_count IS '该附件页数';
COMMENT ON COLUMN archive_attachment.content_hash IS '内容哈希（SHA-256）';
COMMENT ON COLUMN archive_attachment.created_at IS '创建时间';

CREATE TABLE archive_destroy_approval (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint DEFAULT NULL,
  destroy_code varchar(64) NOT NULL,
  archive_ids CLOB NOT NULL,
  destroy_reason varchar(256) NOT NULL,
  applicant_id bigint NOT NULL,
  approver_id bigint DEFAULT NULL,
  second_approver_id bigint DEFAULT NULL,
  approval_status varchar(16) NOT NULL DEFAULT 'PENDING',
  approved_at TIMESTAMP DEFAULT NULL,
  second_approved_at TIMESTAMP DEFAULT NULL,
  destroyed_at TIMESTAMP DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT uk_destroy_code UNIQUE (destroy_code)
);
CREATE INDEX idx_approval_status ON archive_destroy_approval (approval_status);
CREATE INDEX idx_applicant_id ON archive_destroy_approval (applicant_id);
CREATE INDEX idx_created_at ON archive_destroy_approval (created_at);
COMMENT ON TABLE archive_destroy_approval IS '档案销毁审批表';
COMMENT ON COLUMN archive_destroy_approval.id IS '主键ID';
COMMENT ON COLUMN archive_destroy_approval.tenant_id IS '租户ID';
COMMENT ON COLUMN archive_destroy_approval.destroy_code IS '销毁批次号';
COMMENT ON COLUMN archive_destroy_approval.archive_ids IS '待销毁档案ID列表（JSON）';
COMMENT ON COLUMN archive_destroy_approval.destroy_reason IS '销毁原因';
COMMENT ON COLUMN archive_destroy_approval.applicant_id IS '申请人ID';
COMMENT ON COLUMN archive_destroy_approval.approver_id IS '审批人ID（双签第一人）';
COMMENT ON COLUMN archive_destroy_approval.second_approver_id IS '第二审批人（双人审批）';
COMMENT ON COLUMN archive_destroy_approval.approval_status IS '审批状态：PENDING待签/APPROVED双签完成/REJECTED已否决';
COMMENT ON COLUMN archive_destroy_approval.approved_at IS '审批通过时间';
COMMENT ON COLUMN archive_destroy_approval.second_approved_at IS '第二复核通过时间';
COMMENT ON COLUMN archive_destroy_approval.destroyed_at IS '实际销毁时间';
COMMENT ON COLUMN archive_destroy_approval.created_at IS '创建时间';

CREATE TABLE op_archive (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_no varchar(64) NOT NULL,
  archive_code varchar(64) DEFAULT NULL,
  archive_type varchar(20) NOT NULL DEFAULT 'BILL',
  carrier_type varchar(16) NOT NULL DEFAULT 'PAPER',
  archive_year int DEFAULT NULL,
  archive_period varchar(20) DEFAULT NULL,
  ref_id bigint NOT NULL,
  bill_id bigint DEFAULT NULL,
  voucher_id bigint DEFAULT NULL,
  related_ids varchar(1000) DEFAULT NULL,
  ref_no varchar(64) DEFAULT NULL,
  title varchar(300) DEFAULT NULL,
  company_id bigint DEFAULT NULL,
  period_year int DEFAULT NULL,
  period_month int DEFAULT NULL,
  file_id bigint DEFAULT NULL,
  filing_user_id bigint DEFAULT NULL,
  filing_time TIMESTAMP DEFAULT NULL,
  retention_years int DEFAULT '10',
  destroy_date date DEFAULT NULL,
  integrity_hash varchar(64) DEFAULT NULL,
  integrity_status varchar(20) DEFAULT 'UNKNOWN',
  tsa_status varchar(16) NOT NULL DEFAULT 'NOT_CONFIGURED',
  tsa_serial_number varchar(128) DEFAULT NULL,
  tsa_issued_at TIMESTAMP DEFAULT NULL,
  tsa_token BLOB,
  tsa_message varchar(500) DEFAULT NULL,
  signature_status varchar(16) NOT NULL DEFAULT 'WARN',
  signature_message varchar(1000) DEFAULT NULL,
  archive_status varchar(20) DEFAULT 'PENDING',
  lifecycle_stage varchar(24) NOT NULL DEFAULT 'SUBMITTED',
  policy_mode varchar(24) DEFAULT NULL,
  fascicle_count int NOT NULL DEFAULT '0',
  shelved_at TIMESTAMP DEFAULT NULL,
  last_handover_id bigint DEFAULT NULL,
  archived_at TIMESTAMP DEFAULT NULL,
  destroyed_at TIMESTAMP DEFAULT NULL,
  status varchar(20) NOT NULL DEFAULT 'FILED',
  remark varchar(500) DEFAULT NULL,
  create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  proc_inst_id varchar(64) DEFAULT NULL,
  paper_keeper_company_id bigint DEFAULT NULL,
  paper_location varchar(200) DEFAULT NULL,
  box_id bigint DEFAULT NULL,
  scheme_no varchar(64) DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_tenant_archive_no UNIQUE (tenant_id,archive_no)
);
CREATE INDEX idx_tenant ON op_archive (tenant_id);
CREATE INDEX idx_tenant_ref ON op_archive (tenant_id,archive_type,ref_id);
CREATE INDEX idx_proc_inst_id ON op_archive (proc_inst_id);
CREATE INDEX idx_tenant_owner ON op_archive (tenant_id,filing_user_id);
CREATE INDEX idx_tenant_bill ON op_archive (tenant_id,bill_id,archive_type);
CREATE INDEX idx_t_del_comp_ct ON op_archive (tenant_id,del_flag,company_id,create_time);
CREATE INDEX idx_t_del_comp_status ON op_archive (tenant_id,del_flag,company_id,archive_status,archived_at);
CREATE INDEX idx_t_del_comp_status_ct ON op_archive (tenant_id,del_flag,company_id,archive_status,create_time);
CREATE INDEX idx_t_del_status ON op_archive (tenant_id,del_flag,archive_status);
CREATE INDEX idx_tenant_voucher ON op_archive (tenant_id,voucher_id,del_flag);
CREATE INDEX idx_tenant_ref_no ON op_archive (tenant_id,ref_no);
CREATE INDEX idx_tenant_box ON op_archive (tenant_id,box_id);
CREATE INDEX idx_tenant_lifecycle ON op_archive (tenant_id,lifecycle_stage,del_flag);
CREATE INDEX idx_tenant_policy ON op_archive (tenant_id,policy_mode);
COMMENT ON TABLE op_archive IS '档案案卷主表';
COMMENT ON COLUMN op_archive.id IS '主键';
COMMENT ON COLUMN op_archive.tenant_id IS '租户ID【多租户隔离字段】';
COMMENT ON COLUMN op_archive.archive_no IS '档案编号';
COMMENT ON COLUMN op_archive.archive_code IS '档案编码(冗余)';
COMMENT ON COLUMN op_archive.archive_type IS '档案类型:BILL单据/VOUCHER凭证/CONTRACT合同/REPORT报表/OTHER';
COMMENT ON COLUMN op_archive.carrier_type IS '载体类型：PAPER 纸质（原件保管，归档前必须逐件编页）/ ELECTRONIC 电子（按件计数，不强制编页）';
COMMENT ON COLUMN op_archive.archive_year IS '档案年度';
COMMENT ON COLUMN op_archive.archive_period IS '档案期间(YYYY-MM)';
COMMENT ON COLUMN op_archive.ref_id IS '关联主键(单据ID/凭证ID)';
COMMENT ON COLUMN op_archive.bill_id IS '来源单据ID';
COMMENT ON COLUMN op_archive.voucher_id IS '来源凭证ID【凭证穿透的关键列】';
COMMENT ON COLUMN op_archive.related_ids IS '关联ID列表JSON';
COMMENT ON COLUMN op_archive.ref_no IS '关联单号';
COMMENT ON COLUMN op_archive.title IS '档案标题';
COMMENT ON COLUMN op_archive.company_id IS '所属公司';
COMMENT ON COLUMN op_archive.period_year IS '会计年度';
COMMENT ON COLUMN op_archive.period_month IS '会计月份';
COMMENT ON COLUMN op_archive.file_id IS '归档文件ID(sys_file)';
COMMENT ON COLUMN op_archive.filing_user_id IS '归档人';
COMMENT ON COLUMN op_archive.filing_time IS '归档时间';
COMMENT ON COLUMN op_archive.retention_years IS '保管年限';
COMMENT ON COLUMN op_archive.destroy_date IS '到期销毁日期';
COMMENT ON COLUMN op_archive.integrity_hash IS '完整性哈希';
COMMENT ON COLUMN op_archive.integrity_status IS '完整性状态:VERIFIED/MISMATCH/UNKNOWN';
COMMENT ON COLUMN op_archive.tsa_status IS 'RFC3161时间戳状态';
COMMENT ON COLUMN op_archive.tsa_serial_number IS '时间戳序列号';
COMMENT ON COLUMN op_archive.tsa_issued_at IS '时间戳签发时间';
COMMENT ON COLUMN op_archive.tsa_token IS 'RFC3161时间戳令牌';
COMMENT ON COLUMN op_archive.tsa_message IS '时间戳获取或验证说明';
COMMENT ON COLUMN op_archive.signature_status IS 'PDF/OFD电子签名状态';
COMMENT ON COLUMN op_archive.signature_message IS '电子签名验签说明';
COMMENT ON COLUMN op_archive.archive_status IS '归档状态(流程轴):PENDING/ARCHIVING/ARCHIVED/DISPOSED';
COMMENT ON COLUMN op_archive.lifecycle_stage IS '生命周期阶段:SUBMITTED/SORTED/ARCHIVING/SHELVED/IN_USE/DISPOSING/DISPOSED';
COMMENT ON COLUMN op_archive.policy_mode IS '归档政策模式:LEGACY_PAPER(2014前)/ELECTRONIC_ONLY(仅电子)/DUAL/PAPER';
COMMENT ON COLUMN op_archive.fascicle_count IS '分册数';
COMMENT ON COLUMN op_archive.shelved_at IS '实物入柜时间';
COMMENT ON COLUMN op_archive.last_handover_id IS '最近一次实物交接单ID';
COMMENT ON COLUMN op_archive.archived_at IS '归档时间';
COMMENT ON COLUMN op_archive.destroyed_at IS '销毁时间';
COMMENT ON COLUMN op_archive.status IS '保管处置状态:FILED已归档/EXPIRED到期/DESTROYED已销毁';
COMMENT ON COLUMN op_archive.proc_inst_id IS 'source wf process instance id';
COMMENT ON COLUMN op_archive.paper_keeper_company_id IS '原件保管单位；非集中模式必填，集中模式为空';
COMMENT ON COLUMN op_archive.paper_location IS '原件存放位置（非集中模式的原单位库房/柜位）';
COMMENT ON COLUMN op_archive.box_id IS '所属档案盒ID（独立档案系统新增，取件链路：卷→盒→库位）';
COMMENT ON COLUMN op_archive.scheme_no IS '归档方案编号（独立档案系统新增，落行便于核对归档标准）';

CREATE TABLE op_archive_item (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  archive_id bigint NOT NULL,
  fascicle_id bigint DEFAULT NULL,
  seq_no int NOT NULL,
  archive_no varchar(128) DEFAULT NULL,
  bill_type varchar(32) DEFAULT NULL,
  bill_id bigint DEFAULT NULL,
  bill_no varchar(64) DEFAULT NULL,
  voucher_no varchar(64) DEFAULT NULL,
  item_date date DEFAULT NULL,
  title varchar(200) DEFAULT NULL,
  page_from int DEFAULT NULL,
  page_count int DEFAULT NULL,
  file_ids varchar(1000) DEFAULT NULL,
  content_hash varchar(64) DEFAULT NULL,
  amount decimal(18,2) DEFAULT NULL,
  company_id bigint DEFAULT NULL,
  remark varchar(500) DEFAULT NULL,
  create_by bigint DEFAULT NULL,
  create_time TIMESTAMP DEFAULT NULL,
  update_time TIMESTAMP DEFAULT NULL,
  del_flag SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_arc_item_seq UNIQUE (tenant_id,archive_id,seq_no)
);
CREATE INDEX idx_arc_item_bill ON op_archive_item (tenant_id,bill_id,del_flag);
CREATE INDEX idx_arc_item_archive ON op_archive_item (archive_id,del_flag);
CREATE INDEX idx_arc_item_voucher ON op_archive_item (tenant_id,voucher_no,del_flag);
CREATE INDEX idx_tenant_fascicle ON op_archive_item (tenant_id,fascicle_id);
COMMENT ON TABLE op_archive_item IS '案卷卷内件清单（一卷多件）';
COMMENT ON COLUMN op_archive_item.id IS '主键';
COMMENT ON COLUMN op_archive_item.tenant_id IS '租户ID';
COMMENT ON COLUMN op_archive_item.archive_id IS '所属案卷 op_archive.id';
COMMENT ON COLUMN op_archive_item.fascicle_id IS '所属分册ID(ar_fascicle.id)';
COMMENT ON COLUMN op_archive_item.seq_no IS '卷内件号，自 1 连续（DA/T 22 件号）';
COMMENT ON COLUMN op_archive_item.archive_no IS '件级档号';
COMMENT ON COLUMN op_archive_item.bill_type IS '来源单据类型';
COMMENT ON COLUMN op_archive_item.bill_id IS '来源单据主键';
COMMENT ON COLUMN op_archive_item.bill_no IS '来源单据编号（冗余，供卷内目录直显）';
COMMENT ON COLUMN op_archive_item.voucher_no IS '来源凭证号（冗余）【凭证穿透的备用检索键】';
COMMENT ON COLUMN op_archive_item.item_date IS '件日期（业务日期/凭证日期）';
COMMENT ON COLUMN op_archive_item.title IS '件题名（默认取单据标题）';
COMMENT ON COLUMN op_archive_item.page_from IS '起页（P1 编页；纸质卷必填）';
COMMENT ON COLUMN op_archive_item.page_count IS '页数（P1；电子卷以文件数替代）';
COMMENT ON COLUMN op_archive_item.file_ids IS '该件的文件ID清单，逗号串，顺序即卷内文件顺序';
COMMENT ON COLUMN op_archive_item.content_hash IS '件级快照哈希';
COMMENT ON COLUMN op_archive_item.amount IS '件金额（卷合计与审批核对用）';
COMMENT ON COLUMN op_archive_item.company_id IS '件所属公司；禁止跨公司混卷';

CREATE TABLE sys_admin_group (
  id BIGINT IDENTITY(1,1) NOT NULL,
  group_code varchar(64) NOT NULL,
  group_name varchar(128) NOT NULL,
  admin_level varchar(32) NOT NULL DEFAULT 'SYSTEM',
  description varchar(256) DEFAULT NULL,
  builtin SMALLINT NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_admin_group_code UNIQUE (group_code)
);
COMMENT ON TABLE sys_admin_group IS '管理员组';

CREATE TABLE sys_admin_group_member (
  id BIGINT IDENTITY(1,1) NOT NULL,
  group_code varchar(64) NOT NULL,
  username varchar(64) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_admin_group_member UNIQUE (group_code,username)
);
COMMENT ON TABLE sys_admin_group_member IS '管理员组成员';

CREATE TABLE sys_login_log (
  id BIGINT IDENTITY(1,1) NOT NULL,
  username varchar(64) NOT NULL,
  ip varchar(64) DEFAULT NULL,
  result varchar(16) NOT NULL,
  message varchar(256) DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);
CREATE INDEX idx_login_user ON sys_login_log (username,create_time);
COMMENT ON TABLE sys_login_log IS '登录日志（SOX C4/C6）';
COMMENT ON COLUMN sys_login_log.result IS 'SUCCESS/FAILURE';

CREATE TABLE sys_menu (
  id BIGINT IDENTITY(1,1) NOT NULL,
  menu_code varchar(64) NOT NULL,
  menu_name varchar(64) NOT NULL,
  parent_code varchar(64) NOT NULL DEFAULT 'ROOT',
  path varchar(128) DEFAULT NULL,
  icon varchar(64) DEFAULT NULL,
  sort_no int NOT NULL DEFAULT '100',
  visible SMALLINT NOT NULL DEFAULT '1',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT uk_sys_menu_code UNIQUE (menu_code)
);
COMMENT ON TABLE sys_menu IS '菜单/权限项';
COMMENT ON COLUMN sys_menu.menu_code IS '菜单编码=前端路由 name';
COMMENT ON COLUMN sys_menu.path IS '前端路由 path';
COMMENT ON COLUMN sys_menu.icon IS '菜单图标（FA 4.7）';

CREATE TABLE sys_operation_log (
  id BIGINT IDENTITY(1,1) NOT NULL,
  username varchar(64) DEFAULT NULL,
  module varchar(64) DEFAULT NULL,
  oper_type varchar(32) DEFAULT NULL,
  target varchar(128) DEFAULT NULL,
  description varchar(512) DEFAULT NULL,
  ip varchar(64) DEFAULT NULL,
  success SMALLINT NOT NULL DEFAULT '1',
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);
CREATE INDEX idx_oplog_user ON sys_operation_log (username,create_time);
COMMENT ON TABLE sys_operation_log IS '操作审计日志';

CREATE TABLE sys_password_history (
  id BIGINT IDENTITY(1,1) NOT NULL,
  username varchar(64) NOT NULL,
  password_hash varchar(256) NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
);
CREATE INDEX idx_pwd_hist_user ON sys_password_history (username,create_time);
COMMENT ON TABLE sys_password_history IS '口令历史（N次不复用）';

CREATE TABLE sys_permission (
  id BIGINT IDENTITY(1,1) NOT NULL,
  perm_code varchar(96) NOT NULL,
  perm_name varchar(128) NOT NULL,
  perm_type varchar(16) NOT NULL DEFAULT 'BUTTON',
  parent_code varchar(96) DEFAULT NULL,
  url_pattern varchar(256) DEFAULT NULL,
  http_method varchar(16) DEFAULT NULL,
  field_owner varchar(64) DEFAULT NULL,
  sort_no int NOT NULL DEFAULT '100',
  builtin SMALLINT NOT NULL DEFAULT '0',
  description varchar(256) DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT uk_sys_permission_code UNIQUE (perm_code)
);
COMMENT ON TABLE sys_permission IS '权限点目录';
COMMENT ON COLUMN sys_permission.perm_code IS '权限码，如 compliance:archive:list';
COMMENT ON COLUMN sys_permission.perm_type IS 'MENU/BUTTON/API/FIELD';
COMMENT ON COLUMN sys_permission.url_pattern IS 'API 权限对应的 URL 模式';

CREATE TABLE sys_role (
  id BIGINT IDENTITY(1,1) NOT NULL,
  role_code varchar(32) NOT NULL,
  role_name varchar(64) NOT NULL,
  description varchar(256) DEFAULT NULL,
  status varchar(16) NOT NULL DEFAULT 'ACTIVE',
  builtin SMALLINT NOT NULL DEFAULT '0',
  role_type varchar(16) NOT NULL DEFAULT 'BUSINESS',
  parent_role_code varchar(64) DEFAULT NULL,
  org_scope varchar(256) DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_sys_role_code UNIQUE (role_code)
);
COMMENT ON TABLE sys_role IS '系统角色';
COMMENT ON COLUMN sys_role.role_code IS '角色编码，ADMIN=内置管理员';
COMMENT ON COLUMN sys_role.status IS 'ACTIVE/DISABLED';
COMMENT ON COLUMN sys_role.builtin IS '内置角色禁删禁改编码';
COMMENT ON COLUMN sys_role.role_type IS 'GENERIC=通用角色/BUSINESS=业务角色';
COMMENT ON COLUMN sys_role.parent_role_code IS '继承的通用角色编码';
COMMENT ON COLUMN sys_role.org_scope IS '组织范围（空=不限）';

CREATE TABLE sys_role_menu (
  id BIGINT IDENTITY(1,1) NOT NULL,
  role_code varchar(32) NOT NULL,
  menu_code varchar(64) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_role_menu UNIQUE (role_code,menu_code)
);
COMMENT ON TABLE sys_role_menu IS '角色-菜单授权';

CREATE TABLE sys_role_permission (
  id BIGINT IDENTITY(1,1) NOT NULL,
  role_code varchar(32) NOT NULL,
  perm_code varchar(96) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_role_perm UNIQUE (role_code,perm_code)
);
COMMENT ON TABLE sys_role_permission IS '角色-权限授权';

CREATE TABLE sys_security_config (
  id BIGINT IDENTITY(1,1) NOT NULL,
  config_key varchar(64) NOT NULL,
  config_value varchar(256) NOT NULL,
  description varchar(256) DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_sec_config_key UNIQUE (config_key)
);
COMMENT ON TABLE sys_security_config IS '安全策略配置（热生效）';

CREATE TABLE sys_user (
  id BIGINT IDENTITY(1,1) NOT NULL,
  username varchar(64) NOT NULL,
  password_hash varchar(256) NOT NULL,
  real_name varchar(64) DEFAULT NULL,
  status varchar(20) NOT NULL DEFAULT 'ACTIVE',
  tenant_id bigint NOT NULL DEFAULT '1',
  data_scope int NOT NULL DEFAULT '1',
  company_id bigint DEFAULT NULL,
  dept_id bigint DEFAULT NULL,
  pwd_updated_time TIMESTAMP DEFAULT NULL,
  fail_count int NOT NULL DEFAULT '0',
  locked_until TIMESTAMP DEFAULT NULL,
  last_login_time TIMESTAMP DEFAULT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP DEFAULT NULL,
  del_flag int NOT NULL DEFAULT '0',
  PRIMARY KEY (id),
  CONSTRAINT uk_sys_user_username UNIQUE (username)
);
COMMENT ON TABLE sys_user IS '系统用户（照搬BCP bcp_portal_user）';
COMMENT ON COLUMN sys_user.username IS '登录名';
COMMENT ON COLUMN sys_user.password_hash IS 'BCrypt 加盐口令';
COMMENT ON COLUMN sys_user.real_name IS '姓名';
COMMENT ON COLUMN sys_user.status IS 'ACTIVE/DISABLED';
COMMENT ON COLUMN sys_user.tenant_id IS '租户ID';
COMMENT ON COLUMN sys_user.data_scope IS '数据范围1-5';
COMMENT ON COLUMN sys_user.company_id IS '当前纳税主体';
COMMENT ON COLUMN sys_user.dept_id IS '部门ID';
COMMENT ON COLUMN sys_user.pwd_updated_time IS '最近口令更新时间（有效期基准）';
COMMENT ON COLUMN sys_user.fail_count IS '连续口令失败次数';
COMMENT ON COLUMN sys_user.locked_until IS '锁定截止时间';
COMMENT ON COLUMN sys_user.last_login_time IS '最近登录时间';

CREATE TABLE sys_user_permission (
  id BIGINT IDENTITY(1,1) NOT NULL,
  username varchar(64) NOT NULL,
  perm_code varchar(96) NOT NULL,
  grant_type varchar(16) NOT NULL DEFAULT 'ALLOW',
  PRIMARY KEY (id),
  CONSTRAINT uk_user_perm UNIQUE (username,perm_code)
);
COMMENT ON TABLE sys_user_permission IS '用户直授/禁用权限';
COMMENT ON COLUMN sys_user_permission.grant_type IS 'ALLOW/DENY（DENY 恒优先）';

CREATE TABLE sys_user_role (
  id BIGINT IDENTITY(1,1) NOT NULL,
  username varchar(64) NOT NULL,
  role_code varchar(32) NOT NULL,
  create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT uk_user_role UNIQUE (username,role_code)
);
COMMENT ON TABLE sys_user_role IS '用户-角色授权';


CREATE TABLE ar_voucher_change_log (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  biz_type varchar(32) NOT NULL,
  biz_id bigint NOT NULL,
  change_seq bigint NOT NULL,
  field_name varchar(64) NOT NULL,
  field_label varchar(64) DEFAULT NULL,
  old_value varchar(1024) DEFAULT NULL,
  new_value varchar(1024) DEFAULT NULL,
  change_reason varchar(256) DEFAULT NULL,
  changed_by bigint DEFAULT NULL,
  changed_by_name varchar(64) DEFAULT NULL,
  changed_at TIMESTAMP NOT NULL,
  hash_algorithm varchar(16) NOT NULL,
  prev_hash char(64) NOT NULL,
  row_hash char(64) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_voucher_change_seq UNIQUE (tenant_id,biz_type,biz_id,change_seq)
);
CREATE INDEX idx_voucher_change_time ON ar_voucher_change_log (tenant_id,biz_type,biz_id,changed_at);
COMMENT ON TABLE ar_voucher_change_log IS '票面字段级变更留痕（追加式哈希链）';
COMMENT ON COLUMN ar_voucher_change_log.biz_type IS 'STANDARD_VOUCHER / EINVOICE';
COMMENT ON COLUMN ar_voucher_change_log.change_seq IS '同一凭证内从1递增';
COMMENT ON COLUMN ar_voucher_change_log.old_value IS '变更前值';
COMMENT ON COLUMN ar_voucher_change_log.new_value IS '变更后值';
COMMENT ON COLUMN ar_voucher_change_log.row_hash IS 'H(prev_hash + 规范化内容)';

CREATE TABLE ar_voucher_reconcile (
  id BIGINT IDENTITY(1,1) NOT NULL,
  tenant_id bigint NOT NULL,
  biz_type varchar(32) NOT NULL,
  biz_id bigint NOT NULL,
  rule_code varchar(32) NOT NULL,
  rule_name varchar(64) NOT NULL,
  expected_value varchar(256) DEFAULT NULL,
  actual_value varchar(256) DEFAULT NULL,
  status varchar(16) NOT NULL,
  message varchar(512) DEFAULT NULL,
  checked_at TIMESTAMP NOT NULL,
  handled_status varchar(16) NOT NULL DEFAULT 'PENDING',
  handled_by bigint DEFAULT NULL,
  handled_at TIMESTAMP DEFAULT NULL,
  handle_remark varchar(256) DEFAULT NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_voucher_reconcile UNIQUE (tenant_id,biz_type,biz_id,rule_code)
);
CREATE INDEX idx_voucher_reconcile_status ON ar_voucher_reconcile (tenant_id,status,handled_status);
COMMENT ON TABLE ar_voucher_reconcile IS '票面与入账一致性比对结果';
COMMENT ON COLUMN ar_voucher_reconcile.rule_code IS 'VOUCHER_EXISTS / AMOUNT_MATCH / PERIOD_MATCH';
COMMENT ON COLUMN ar_voucher_reconcile.status IS 'PASS / DIFF / SKIP';
COMMENT ON COLUMN ar_voucher_reconcile.handled_status IS 'PENDING / CONFIRMED / IGNORED';

-- 审计哈希链只允许追加，禁止 UPDATE/DELETE。
CREATE OR REPLACE TRIGGER tr_ar_audit_chain_no_update BEFORE UPDATE ON ar_audit_log_chain
FOR EACH ROW
DECLARE blocked EXCEPTION;
BEGIN RAISE blocked; END;
CREATE OR REPLACE TRIGGER tr_ar_audit_chain_no_delete BEFORE DELETE ON ar_audit_log_chain
FOR EACH ROW
DECLARE blocked EXCEPTION;
BEGIN RAISE blocked; END;

-- 票面变更留痕同样只允许追加，禁止改写历史。
CREATE OR REPLACE TRIGGER tr_ar_voucher_change_no_update BEFORE UPDATE ON ar_voucher_change_log
FOR EACH ROW
DECLARE blocked EXCEPTION;
BEGIN RAISE blocked; END;
CREATE OR REPLACE TRIGGER tr_ar_voucher_change_no_delete BEFORE DELETE ON ar_voucher_change_log
FOR EACH ROW
DECLARE blocked EXCEPTION;
BEGIN RAISE blocked; END;
