-- V1.9.9 调阅审批意见（驳回原因）
-- 背景：调阅申请驳回后只有结论没有原因，审批时间线无法回答“为什么不让看”。
-- 变更：archive_access_log 增加 approval_remark；驳回时由服务层强制非空。
-- 回滚：ALTER TABLE `archive_access_log` DROP COLUMN `approval_remark`;

ALTER TABLE `archive_access_log`
  ADD COLUMN `approval_remark` VARCHAR(256) DEFAULT NULL COMMENT '审批意见（驳回原因必填）' AFTER `approval_status`;
