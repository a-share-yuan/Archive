-- =============================================================================
-- 第三阶段 · 附件回收站（KingbaseES 一次性脚本）
-- =============================================================================

ALTER TABLE archive_attachment ADD del_flag int DEFAULT 0 NOT NULL;
ALTER TABLE archive_attachment ADD deleted_at timestamp DEFAULT NULL;

INSERT INTO sys_menu (menu_code, menu_name, parent_code, path, icon, sort_no)
SELECT 'archiveRecycle', '回收站', 'ROOT', '/recycle', 'fa-recycle', 76
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE menu_code = 'archiveRecycle');

INSERT INTO sys_role_menu (role_code, menu_code)
SELECT 'ADMIN', 'archiveRecycle'
WHERE NOT EXISTS (SELECT 1 FROM sys_role_menu WHERE role_code = 'ADMIN' AND menu_code = 'archiveRecycle');

INSERT INTO sys_role_menu (role_code, menu_code)
SELECT 'ARCHIVE_CLERK', 'archiveRecycle'
WHERE NOT EXISTS (SELECT 1 FROM sys_role_menu WHERE role_code = 'ARCHIVE_CLERK' AND menu_code = 'archiveRecycle');
