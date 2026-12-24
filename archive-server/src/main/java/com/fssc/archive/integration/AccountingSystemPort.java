package com.fssc.archive.integration;

import java.util.List;

/**
 * 会计系统集成契约 —— 档案系统访问会计主数据的唯一通道。
 *
 * <p>档案系统通过本契约访问会计主数据，不直接依赖会计域的用户、凭证或流程实现类。
 * 契约屏蔽 HTTP、消息或本地直连等集成方式。</p>
 *
 * <p><b>铁律</b>：档案域内<b>不得</b>再出现 {@code com.fssc.system.*}、
 * {@code com.fssc.sharing.*}、{@code com.fssc.workflow.*} 的 import。
 * 跨域一律走本包。
 *
 * <p><b>实现方</b>：{@link AccountingSystemHttpClient}（生产，走会计系统 REST）
 * 与 {@link AccountingSystemStubClient}（单机/开发，取不到时降级为空值）。
 */
public interface AccountingSystemPort {

    /**
     * 按凭证号查凭证（用于档案与凭证的关联校验）。
     *
     * @param tenantId   租户
     * @param voucherNo  凭证号
     * @return 凭证摘要；不存在返回 null
     */
    VoucherBrief findVoucherByNo(Long tenantId, String voucherNo);

    /**
     * 按凭证 ID 查凭证。
     *
     * @param tenantId  租户
     * @param voucherId 凭证 ID
     * @return 凭证摘要；不存在返回 null
     */
    VoucherBrief findVoucherById(Long tenantId, Long voucherId);

    /**
     * 取凭证的原始凭证附件（发票 / 单据 / 影像）。
     *
     * <p>凭证页直接读取电子件，不做扫描、不反查发票号。
     *
     * @param tenantId  租户
     * @param voucherId 凭证 ID
     * @return 附件列表；无附件返回空列表
     */
    List<SourceAttachment> listVoucherAttachments(Long tenantId, Long voucherId);

    /**
     * 取单据的附件（档案按单据归档时的来源件）。
     *
     * @param tenantId 租户
     * @param billId   单据 ID
     * @return 附件列表；无附件返回空列表
     */
    List<SourceAttachment> listBillAttachments(Long tenantId, Long billId);

    /**
     * 取用户显示名（借阅单 / 销毁单的申请人回填）。
     *
     * @param tenantId 租户
     * @param userId   用户 ID
     * @return 显示名；查不到返回 null（调用方留空，不猜）
     */
    String resolveUserName(Long tenantId, Long userId);

    /**
     * 按角色码取用户列表（到期预警作业的收件人筛选）。
     *
     * @param tenantId 租户
     * @param roleCode 角色码，如 {@code FM_ARCHIVIST}
     * @return 用户 ID 列表；无匹配返回空列表
     */
    List<Long> listUserIdsByRole(Long tenantId, String roleCode);

    /**
     * 取文件的完整性摘要（算卷级 / 件级哈希）。
     *
     * @param tenantId 租户
     * @param fileIds  文件 ID 集合
     * @return 文件 ID → MD5 摘要
     */
    java.util.Map<Long, String> getFileDigests(Long tenantId, List<Long> fileIds);

    /**
     * 按文件 ID 集合取文件元数据（卷内文件清单直显文件名用）。
     *
     * @param tenantId 租户
     * @param fileIds  文件 ID 集合
     * @return 文件元数据；查不到的文件不在结果中
     */
    List<com.fssc.archive.integration.model.SysFile> listFiles(Long tenantId, List<Long> fileIds);

    /**
     * 生成文件下载令牌（卷内件在线预览 / 取证包导出）。
     *
     * @param tenantId 租户
     * @param fileId   文件 ID
     * @return 下载令牌；取不到返回 null
     */
    String createDownloadToken(Long tenantId, Long fileId);

    /**
     * 下载文件本体字节（取证包入包 / 四性可用性检测用）。
     *
     * <p>与 {@link #createDownloadToken} 不同：令牌只给前端预览，本方法返回可直接落盘的字节。
     * 生产走会计系统桥接 {@code /file/{id}/download}；桩模式生成演示用真实文件。
     * 取不到返回 {@code null}（调用方据此标注"文件本体缺失"，不静默当成功）。
     *
     * @param tenantId 租户
     * @param fileId   文件 ID
     * @return 文件字节 + 元信息；取不到返回 null
     */
    default FileBytes downloadFile(Long tenantId, Long fileId) {
        return null;
    }

    /** 文件本体下载结果。 */
    record FileBytes(byte[] content, String fileName, String contentType) {
    }

    /**
     * 判定公司是否为"原件留存原单位"模式（非集中归档）。
     *
     * <p>对应 {@code sys_company.archive_mode != 'CENTRAL'}。
     *
     * @param tenantId  租户
     * @param companyId 公司 ID
     * @return true 表示原件留原单位，归档需豁免
     */
    boolean isNonCentralArchive(Long tenantId, Long companyId);

    /**
     * 取档案号（编号规则由会计系统统一管理，档案系统不自建号段）。
     *
     * @param tenantId 租户
     * @param ruleCode 规则码，如 {@code ARCHIVE}
     * @return 生成的编号
     */
    String nextNumber(Long tenantId, String ruleCode);

    /**
     * 发起流程（归档 / 借阅 / 销毁三条）。
     *
     * @param tenantId 租户
     * @param bizType  流程键，如 {@code FM_ARCHIVE}
     * @param bizId    业务主键
     * @param userId   发起人
     * @param title    标题
     * @return 流程实例 ID
     */
    String startFlow(Long tenantId, String bizType, Long bizId, Long userId, String title);

    /**
     * 判据：某业务是否已有在途流程（防重复发起）。
     *
     * @param tenantId 租户
     * @param bizType  流程键
     * @param bizId    业务主键
     * @return true 表示存在在途流程
     */
    boolean hasActiveTask(Long tenantId, String bizType, Long bizId);

    /**
     * 查询归档流程实例号（只读补充，不写库）。
     *
     * @param tenantId  租户
     * @param bizType   流程键
     * @param archiveIds 档案 ID 集合
     * @return 档案 ID → 流程实例 ID（无流程的档案不在结果中）
     */
    java.util.Map<Long, String> findArchiveFlowKeys(Long tenantId, String bizType, List<Long> archiveIds);

    /**
     * 记录档案状态跃迁审计（写会计系统的审计流水）。
     *
     * @param tenantId 租户
     * @param bizType  业务类型
     * @param bizId    业务主键
     * @param bizNo    业务编号
     * @param objType  对象类型
     * @param objId    对象 ID
     * @param action   动作（ARCHIVE / UPDATE / DESTROY / BORROW …）
     * @param beforeJson 变更前快照 JSON（可空）
     * @param afterJson  变更后快照 JSON（可空）
     * @param remark   备注
     */
    void recordAudit(Long tenantId, String bizType, Long bizId, String bizNo,
                     String objType, String objId, String action,
                     String beforeJson, String afterJson, String remark);

    /**
     * 取待归档单据清单（档案系统据此发起批量归档）。
     *
     * @param tenantId  租户
     * @param companyId 公司 ID（可空＝不限）
     * @param limit     条数上限
     * @return 待归档单据
     */
    List<PendingBill> listPendingArchiveBills(Long tenantId, Long companyId, int limit);

    /**
     * 取单据归档所需的完整快照（归档时写案卷元数据用）。
     *
     * @param tenantId 租户
     * @param billId   单据 ID
     * @return 单据快照；不存在返回 null
     */
    BillSnapshot findBillForArchive(Long tenantId, Long billId);

    /**
     * 回写单据"已归档"标记。
     *
     * @param tenantId 租户
     * @param billId   单据 ID
     */
    void markBillArchived(Long tenantId, Long billId);

    /**
     * 把源文件迁入档案存储区（原件留存的物理动作在会计系统侧完成）。
     *
     * @param tenantId 租户
     * @param fileId   文件 ID
     * @return 迁移后的文件元数据
     */
    SourceAttachment moveFileToArchive(Long tenantId, Long fileId);

    /**
     * 发送站内信 / 通知（到期预警等）。
     *
     * @param tenantId  租户
     * @param toUserIds 收件人
     * @param title     标题
     * @param content   正文
     */
    void notify(Long tenantId, List<Long> toUserIds, String title, String content);

    /**
     * 待归档单据快照。
     *
     * @param billId    单据 ID
     * @param billNo    单据号
     * @param companyId 公司 ID
     * @param period    会计期间
     * @param amount    金额
     * @param voucherNo 凭证号（可空）
     * @param title     标题
     */
    record PendingBill(Long billId, String billNo, Long companyId, String period,
                       java.math.BigDecimal amount, String voucherNo, String title) {
    }

    /**
     * 单据归档快照。
     *
     * @param billId    单据 ID
     * @param billNo    单据号
     * @param companyId 公司 ID
     * @param period    会计期间
     * @param amount    金额
     * @param voucherNo 凭证号（可空）
     * @param title     标题
     * @param paperSigned 实物是否已签收（决定能否归档）
     */
    record BillSnapshot(Long billId, String billNo, Long companyId, String period,
                        java.math.BigDecimal amount, String voucherNo, String title,
                        Boolean paperSigned) {
    }
}
