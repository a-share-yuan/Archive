-- 达梦 DM8 新库初始化种子
-- 仅包含内置角色、菜单、权限、安全配置、归档规则与模板。
-- 不包含默认管理员账号或任何口令哈希；部署后须按受控流程创建首个管理员并授予 ADMIN 角色。

-- 来源 V1.0.0_archive_baseline.sql:272
INSERT INTO ar_archive_rule
  (tenant_id,biz_type,rule_name,retention_years,group_rule,numbering_rule,enabled,effective_from,remark,create_time)
VALUES
  (1,'BILL','原始凭证/报销单据',30,'PER_MONTH','DA-{YEAR}-{MONTH}-{SEQ}',1,NULL,
   '《会计档案管理办法》原始凭证 30 年；按月组卷',CURRENT_TIMESTAMP),
  (1,'VOUCHER','会计凭证',30,'PER_MONTH','PZ-{YEAR}-{MONTH}-{SEQ}',1,NULL,
   '《会计档案管理办法》会计账簿 30 年',CURRENT_TIMESTAMP),
  (1,'CONTRACT','合同',30,'PER_YEAR','HT-{YEAR}-{SEQ}',1,NULL,
   '合同类档案参照 30 年',CURRENT_TIMESTAMP),
  (1,'REPORT','财务报表',10,'PER_YEAR','BB-{YEAR}-{SEQ}',1,NULL,
   '《会计档案管理办法》季度/半年度财务会计报告 10 年',CURRENT_TIMESTAMP),
  (1,'ALL','通用兜底规则',10,'PER_YEAR','DA-{YEAR}-{SEQ}',1,NULL,
   '未匹配业务类型时的兜底规则',CURRENT_TIMESTAMP);

-- 来源 V1.1.0_lifecycle.sql:273
INSERT INTO ar_archive_rule
  (tenant_id,biz_type,rule_name,retention_years,group_rule,numbering_rule,enabled,effective_from,remark,create_time)
SELECT 1, 'INVOICE', 'AP发票(含发货单)', 30, 'PER_MONTH', 'FP-{YEAR}-{MONTH}-{SEQ}', 1, NULL,
       'PPT档案类型:AP发票（含以对方为准的发货单）；原始凭证30年', CURRENT_TIMESTAMP
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM (SELECT * FROM ar_archive_rule) r
  WHERE r.tenant_id = 1 AND r.biz_type = 'INVOICE'
);

-- 来源 V1.2.0_rbac.sql:185
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.min.length','10','口令最小长度' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.min.length');

-- 来源 V1.2.0_rbac.sql:186
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.max.length','32','口令最大长度' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.max.length');

-- 来源 V1.2.0_rbac.sql:187
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.complexity','true','是否要求大小写+数字+符号' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.complexity');

-- 来源 V1.2.0_rbac.sql:188
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.history.count','5','历史N次不复用' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.history.count');

-- 来源 V1.2.0_rbac.sql:189
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.expire.days','90','口令有效期天数' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.expire.days');

-- 来源 V1.2.0_rbac.sql:190
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.remind.days','7','到期提前提醒天数' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.remind.days');

-- 来源 V1.2.0_rbac.sql:191
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.lock.threshold','5','连续失败锁定阈值' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.lock.threshold');

-- 来源 V1.2.0_rbac.sql:192
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'pwd.lock.minutes','30','锁定时长分钟' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='pwd.lock.minutes');

-- 来源 V1.2.0_rbac.sql:193
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'auth.captcha.enabled','true','登录验证码开关' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='auth.captcha.enabled');

-- 来源 V1.2.0_rbac.sql:194
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'session.max','3','同账号最大并发会话' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='session.max');

-- 来源 V1.2.0_rbac.sql:195
INSERT INTO sys_security_config (config_key, config_value, description) SELECT 'session.strategy','KICK_OLD','会话超限策略KICK_OLD/REJECT_NEW' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_security_config WHERE config_key='session.strategy');

-- 来源 V1.2.0_rbac.sql:200
INSERT INTO sys_role (role_code,role_name,description,status,builtin,role_type) SELECT 'ADMIN','系统管理员','内置管理员，全部权限','ACTIVE',1,'GENERIC' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code='ADMIN');

-- 来源 V1.2.0_rbac.sql:201
INSERT INTO sys_role (role_code,role_name,description,status,builtin,role_type) SELECT 'ARCHIVE_CLERK','档案管理员','归档/库位/借阅/销毁日常操作','ACTIVE',1,'BUSINESS' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code='ARCHIVE_CLERK');

-- 来源 V1.2.0_rbac.sql:202
INSERT INTO sys_role (role_code,role_name,description,status,builtin,role_type) SELECT 'ARCHIVE_AUDITOR','审计查询员','只读凭证穿透与取证包','ACTIVE',1,'BUSINESS' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code='ARCHIVE_AUDITOR');

-- 来源 V1.2.0_rbac.sql:204
INSERT INTO sys_admin_group (group_code,group_name,admin_level,description,builtin) SELECT 'SYS_ADMIN','系统管理员组','SYSTEM','系统最高管理组',1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_admin_group WHERE group_code='SYS_ADMIN');

-- 来源 V1.2.0_rbac.sql:209
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'voucherTrace','凭证穿透','ROOT','/voucher/trace','fa-search',10 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='voucherTrace');

-- 来源 V1.2.0_rbac.sql:210
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'lifecycle','生命周期工作台','ROOT','/lifecycle','fa-tasks',20 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='lifecycle');

-- 来源 V1.2.0_rbac.sql:211
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'archiveFiling','归档整理','ROOT','/archive/filing','fa-archive',30 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='archiveFiling');

-- 来源 V1.2.0_rbac.sql:212
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'archiveLibrary','档案库','ROOT','/archive/library','fa-book',40 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='archiveLibrary');

-- 来源 V1.2.0_rbac.sql:213
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'archiveAccess','借阅利用','ROOT','/archive/access','fa-exchange',50 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='archiveAccess');

-- 来源 V1.2.0_rbac.sql:214
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'archiveDestroy','鉴定销毁','ROOT','/archive/destroy','fa-trash',60 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='archiveDestroy');

-- 来源 V1.2.0_rbac.sql:215
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'shelf','库位与档案盒','ROOT','/shelf','fa-building-o',70 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='shelf');

-- 来源 V1.2.0_rbac.sql:216
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'rule','归档规则','ROOT','/rule','fa-cog',80 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='rule');

-- 来源 V1.2.0_rbac.sql:217
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'sysUser','用户管理','SYS','/sys/user','fa-users',90 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='sysUser');

-- 来源 V1.2.0_rbac.sql:218
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'sysRole','角色管理','SYS','/sys/role','fa-user-secret',100 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='sysRole');

-- 来源 V1.2.0_rbac.sql:219
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'sysMenu','菜单管理','SYS','/sys/menu','fa-bars',110 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='sysMenu');

-- 来源 V1.2.0_rbac.sql:220
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'sysPermission','权限点管理','SYS','/sys/permission','fa-key',120 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='sysPermission');

-- 来源 V1.2.0_rbac.sql:221
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'sysLoginLog','登录日志','SYS','/sys/login-log','fa-history',130 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='sysLoginLog');

-- 来源 V1.2.0_rbac.sql:222
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'SYS','系统管理','ROOT','/sys','fa-cogs',900 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='SYS');

-- 来源 V1.2.0_rbac.sql:227
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archive:list','档案查看','API',10,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archive:list');

-- 来源 V1.2.0_rbac.sql:228
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archive:create','档案归档/编辑','API',20,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archive:create');

-- 来源 V1.2.0_rbac.sql:229
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archive:archive','档案正式归档','API',30,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archive:archive');

-- 来源 V1.2.0_rbac.sql:230
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archive:destroy','档案销毁','API',40,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archive:destroy');

-- 来源 V1.2.0_rbac.sql:231
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archiveaccess:list','借阅查看','API',50,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archiveaccess:list');

-- 来源 V1.2.0_rbac.sql:232
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archiveaccess:request','借阅申请','API',60,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archiveaccess:request');

-- 来源 V1.2.0_rbac.sql:233
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archiveaccess:approve','借阅审批','API',70,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archiveaccess:approve');

-- 来源 V1.2.0_rbac.sql:234
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'compliance:archivedestroy:list','销毁鉴定查看','API',80,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='compliance:archivedestroy:list');

-- 来源 V1.2.0_rbac.sql:235
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:user:list','用户管理','API',200,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:user:list');

-- 来源 V1.2.0_rbac.sql:236
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:role:list','角色管理','API',210,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:role:list');

-- 来源 V1.2.0_rbac.sql:237
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:menu:list','菜单管理','API',220,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:menu:list');

-- 来源 V1.2.0_rbac.sql:238
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:permission:list','权限点管理','API',230,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:permission:list');

-- 来源 V1.2.0_rbac.sql:239
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:loginlog:list','登录日志查询','API',240,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:loginlog:list');

-- 来源 V1.2.0_rbac.sql:252
INSERT INTO sys_role_menu (role_code,menu_code) SELECT 'ADMIN',menu_code FROM sys_menu WHERE NOT EXISTS (SELECT 1 FROM sys_role_menu WHERE role_code='ADMIN' AND menu_code=sys_menu.menu_code);

-- 来源 V1.2.0_rbac.sql:255
INSERT INTO sys_role_menu (role_code,menu_code) SELECT 'ARCHIVE_CLERK',m.menu_code FROM sys_menu m WHERE m.menu_code IN ('voucherTrace','lifecycle','archiveFiling','archiveLibrary','archiveAccess','archiveDestroy','shelf','rule') AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.role_code='ARCHIVE_CLERK' AND rm.menu_code=m.menu_code);

-- 来源 V1.2.0_rbac.sql:256
INSERT INTO sys_role_permission (role_code,perm_code) SELECT 'ARCHIVE_CLERK',p.perm_code FROM sys_permission p WHERE p.perm_code LIKE 'compliance:%' AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp WHERE rp.role_code='ARCHIVE_CLERK' AND rp.perm_code=p.perm_code);

-- 来源 V1.2.0_rbac.sql:259
INSERT INTO sys_role_menu (role_code,menu_code) SELECT 'ARCHIVE_AUDITOR',m.menu_code FROM sys_menu m WHERE m.menu_code IN ('voucherTrace','archiveLibrary') AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.role_code='ARCHIVE_AUDITOR' AND rm.menu_code=m.menu_code);

-- 来源 V1.2.0_rbac.sql:260
INSERT INTO sys_role_permission (role_code,perm_code) SELECT 'ARCHIVE_AUDITOR',p.perm_code FROM sys_permission p WHERE p.perm_code IN ('compliance:archive:list','compliance:archiveaccess:list','compliance:archivedestroy:list') AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp WHERE rp.role_code='ARCHIVE_AUDITOR' AND rp.perm_code=p.perm_code);

-- 来源 V1.9.3_metadata_archive_no.sql:97
INSERT INTO ar_metadata_template
    (tenant_id, template_code, template_name, biz_type, fields_json, enabled)
VALUES
    (1, 'VOUCHER_BASIC', '会计凭证基础元数据', 'VOUCHER', '[{"code":"voucherNo","label":"凭证号","type":"text","required":true},{"code":"voucherDate","label":"凭证日期","type":"date","required":false},{"code":"amount","label":"金额","type":"number","required":false},{"code":"counterparty","label":"对方单位","type":"text","required":false},{"code":"invoiceNo","label":"发票号","type":"text","required":false}]', 1),
    (1, 'LEDGER_BASIC', '会计账簿基础元数据', 'LEDGER', '[{"code":"accountYear","label":"会计年度","type":"text","required":true},{"code":"accountPeriod","label":"会计期间","type":"text","required":false},{"code":"bookName","label":"账簿名称","type":"text","required":false}]', 1);

-- 来源 V1.9.3_metadata_archive_no.sql:103
INSERT INTO ar_archive_no_rule
    (tenant_id, rule_code, rule_name, biz_type, template, fond_no, catalog_no, enabled, priority)
VALUES
    (1, 'DEFAULT', '默认档号规则', NULL, '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}', '00', '01', 1, 0);

-- 来源 V1.9.6_archive_security_audit.sql:32
INSERT INTO sys_role (role_code,role_name,description,status,builtin,role_type)
SELECT 'SECURITY_OFFICER','安全保密员','账号安全策略与口令重置，不得兼任系统管理员或安全审计员','ACTIVE',1,'GENERIC'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code='SECURITY_OFFICER');

-- 来源 V1.9.6_archive_security_audit.sql:35
INSERT INTO sys_role (role_code,role_name,description,status,builtin,role_type)
SELECT 'SECURITY_AUDITOR','安全审计员','只读查询并验证操作审计哈希链，不得兼任其他安全角色','ACTIVE',1,'GENERIC'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_code='SECURITY_AUDITOR');

-- 来源 V1.9.6_archive_security_audit.sql:39
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:security:manage','安全保密管理','API',250,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:security:manage');

-- 来源 V1.9.6_archive_security_audit.sql:40
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:audit:list','操作审计查询','API',260,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:audit:list');

-- 来源 V1.9.6_archive_security_audit.sql:41
INSERT INTO sys_permission (perm_code,perm_name,perm_type,sort_no,builtin) SELECT 'sys:audit:verify','审计链完整性验证','API',270,1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE perm_code='sys:audit:verify');

-- 来源 V1.9.6_archive_security_audit.sql:43
INSERT INTO sys_menu (menu_code,menu_name,parent_code,path,icon,sort_no) SELECT 'securityAudit','操作审计','ROOT','/security/audit','fa-shield',850 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code='securityAudit');

-- 来源 V1.9.6_archive_security_audit.sql:45
INSERT INTO sys_role_menu (role_code,menu_code) SELECT 'SECURITY_OFFICER',m.menu_code FROM sys_menu m WHERE m.menu_code IN ('SYS','sysUser','sysLoginLog') AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.role_code='SECURITY_OFFICER' AND rm.menu_code=m.menu_code);

-- 来源 V1.9.6_archive_security_audit.sql:46
INSERT INTO sys_role_permission (role_code,perm_code) SELECT 'SECURITY_OFFICER',p.perm_code FROM sys_permission p WHERE p.perm_code IN ('sys:user:list','sys:role:list','sys:loginlog:list','sys:security:manage') AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp WHERE rp.role_code='SECURITY_OFFICER' AND rp.perm_code=p.perm_code);

-- 来源 V1.9.6_archive_security_audit.sql:47
INSERT INTO sys_role_menu (role_code,menu_code) SELECT 'SECURITY_AUDITOR','securityAudit' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_menu WHERE role_code='SECURITY_AUDITOR' AND menu_code='securityAudit');

-- 来源 V1.9.6_archive_security_audit.sql:48
INSERT INTO sys_role_permission (role_code,perm_code) SELECT 'SECURITY_AUDITOR',p.perm_code FROM sys_permission p WHERE p.perm_code IN ('sys:audit:list','sys:audit:verify') AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp WHERE rp.role_code='SECURITY_AUDITOR' AND rp.perm_code=p.perm_code);

-- 确保 ADMIN 覆盖后续版本新增的全部菜单。
INSERT INTO sys_role_menu (role_code, menu_code)
SELECT 'ADMIN', menu_code FROM sys_menu
WHERE NOT EXISTS (SELECT 1 FROM sys_role_menu WHERE role_code = 'ADMIN' AND menu_code = sys_menu.menu_code);
