-- =============================================================================
-- V1.6.0 四性检测（真实性 / 完整性 / 可用性 / 安全性）
--
-- 背景：原系统只有 MD5 完整性快照一维（op_archive.integrity_hash），
--       真实性、可用性、安全性无独立检测项与报告，无法支撑 GB/T 39784 测评举证。
-- 本表按「一次检测一行」留痕，四维各自记录结论与判定依据，报告文件路径落盘可下载。
--
-- 幂等：可重复执行。
-- =============================================================================

CREATE TABLE IF NOT EXISTS ar_four_nature_check (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    tenant_id           BIGINT       NOT NULL COMMENT '租户ID',
    archive_id          BIGINT       NOT NULL COMMENT '档案卷ID（op_archive.id）',
    archive_no          VARCHAR(64)  DEFAULT NULL COMMENT '档案编号（冗余，便于列表展示）',
    check_no            VARCHAR(64)  NOT NULL COMMENT '检测批次号（FN+yyyyMMddHHmmss+序号）',
    check_time          DATETIME     NOT NULL COMMENT '检测时间',
    operator            VARCHAR(64)  DEFAULT NULL COMMENT '检测人',

    authenticity_status VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '真实性：PASS/WARN/FAIL',
    authenticity_detail VARCHAR(1000) DEFAULT NULL COMMENT '真实性判定依据',

    integrity_status    VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '完整性：PASS/WARN/FAIL',
    integrity_detail    VARCHAR(1000) DEFAULT NULL COMMENT '完整性判定依据',

    usability_status    VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '可用性：PASS/WARN/FAIL',
    usability_detail    VARCHAR(1000) DEFAULT NULL COMMENT '可用性判定依据',

    security_status     VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '安全性：PASS/WARN/FAIL',
    security_detail     VARCHAR(1000) DEFAULT NULL COMMENT '安全性判定依据',

    overall_status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '总判定：PASS/WARN/FAIL',
    score               INT          DEFAULT NULL COMMENT '得分（百分制，四维加权）',
    report_path         VARCHAR(500) DEFAULT NULL COMMENT '检测报告文件路径（HTML）',
    trigger_source      VARCHAR(32)  DEFAULT 'MANUAL' COMMENT '触发来源：MANUAL/ARCHIVE_GATE',

    create_time         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         DATETIME     DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
    del_flag            TINYINT      NOT NULL DEFAULT 0,

    PRIMARY KEY (id),
    KEY idx_fnc_tenant_archive (tenant_id, archive_id),
    KEY idx_fnc_check_no (check_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '档案四性检测记录';
