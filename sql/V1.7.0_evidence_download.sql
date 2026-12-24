-- =============================================================================
-- V1.7.0 取证包下载留痕
--
-- 背景：取证包（审计/税务调阅导出）原先只把 print_status 置 PRINTED，
--       既不记"谁、什么时候、为什么用途、从哪个 IP"下载，也无法追溯外传范围，
--       不满足审计取证的使用留痕要求。
-- 本表按「一次下载一行」记录，与 ZIP 内的受控水印说明一一对应。
--
-- 幂等：可重复执行。
-- =============================================================================

CREATE TABLE IF NOT EXISTS ar_evidence_download (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id     BIGINT       NOT NULL COMMENT '租户ID',
    package_id    BIGINT       DEFAULT NULL COMMENT '取证包ID（ar_evidence_package.id）',
    package_no    VARCHAR(64)  NOT NULL COMMENT '取证包编号',
    operator      VARCHAR(64)  DEFAULT NULL COMMENT '下载人（账号）',
    operator_name VARCHAR(64)  DEFAULT NULL COMMENT '下载人姓名',
    purpose       VARCHAR(200) DEFAULT NULL COMMENT '调阅用途（审计/税务/内控等）',
    client_ip     VARCHAR(64)  DEFAULT NULL COMMENT '客户端IP',
    user_agent    VARCHAR(300) DEFAULT NULL COMMENT '客户端标识',
    file_count    INT          DEFAULT NULL COMMENT '包内文件数',
    download_time DATETIME     NOT NULL COMMENT '下载时间',

    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    del_flag      TINYINT      NOT NULL DEFAULT 0,

    PRIMARY KEY (id),
    KEY idx_ed_tenant_pkg (tenant_id, package_no),
    KEY idx_ed_time (download_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '取证包下载留痕';
