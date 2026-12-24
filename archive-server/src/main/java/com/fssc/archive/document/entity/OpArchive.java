package com.fssc.archive.document.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 电子会计档案（op_archive，带 tenant_id）。
 * 无 create_by/update_by，按真实列独立声明。
 */
@Data
@TableName("op_archive")
public class OpArchive implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    @JsonIgnore
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 档案编号（租户内唯一） */
    private String archiveNo;

    /** 档案编码(冗余) */
    private String archiveCode;
    /** BILL单据/VOUCHER凭证/CONTRACT合同/REPORT报表/OTHER */
    private String archiveType;

    /**
     * 载体类型：PAPER 纸质（原件保管，归档前必须逐件编页）/ ELECTRONIC 电子（按件计数，不强制编页）。
     *
     * <p><b>载体约束</b>：{@code preArchiveFailures} 校验件号连续与纸质卷编页。
     * 本列默认 {@code PAPER}，避免存量纸质卷因默认电子而跳过编页校验；
     * 电子卷需显式设置为 {@code ELECTRONIC}。</p>
     */
    private String carrierType;

    /** 档案年度 */
    private Integer archiveYear;

    /** 档案期间 */
    private String archivePeriod;
    /** 关联主键（单据ID/凭证ID） */
    private Long refId;

    /** 单据ID */
    private Long billId;

    /**
     * 来源单据编号（读侧补充）。
     *
     * <p>由 {@code ArchiveService.fillSourceBillNo} 按单据载体类型回填；非单据载体保持 null。</p>
     */
    @TableField(exist = false)
    private String billNo;

    /** 来源单据的审批流程实例ID，使档案可反查"是哪次审批产生的" */
    private String procInstId;

    /**
     * 档案自身归档审批流（FM_ARCHIVE，bizId＝op_archive.id）的流程实例号。
     * {@link #procInstId} 存来源单据的审批实例，两者语义不同，不能互相替代。
     *
     * <p>本列为读侧补充，由 {@code ArchiveService.fillArchiveFlowKey} 按
     * {@code wf_instance(biz_type='FM_ARCHIVE', biz_id=档案ID)} 最新一条填充，
     * 不写流程表。档案行同时保留来源单据实例号与归档审批实例号。</p>
     */
    @TableField(exist = false)
    private String archiveProcInstId;

    /** 归档审批流自身状态（读侧补充，同上；未发起归档流则为空） */
    @TableField(exist = false)
    private String archiveFlowStatus;

    /** 凭证ID */
    private Long voucherId;

    /** 关联ID列表JSON */
    private String relatedIds;
    private String refNo;
    private String title;
    private Long companyId;
    private Integer periodYear;
    private Integer periodMonth;
    /** 归档文件ID（sys_file） */
    private Long fileId;
    private Long filingUserId;
    private LocalDateTime filingTime;
    /** 保管年限 */
    private Integer retentionYears;

    /**
     * 原件保管单位：非集中管理时纸质原件的保管法人公司 ID；集中管理时为空。
     */
    private Long paperKeeperCompanyId;

    /** 原件存放位置：非集中模式下的具体存放地点，集中模式为空。 */
    private String paperLocation;

    /** 到期销毁日期 */
    private LocalDate destroyDate;

    /**
     * 完整性哈希：由 {@code ArchiveIntegrityService.snapshot} 统一计算。
     * 输入包括档案身份、业务键、载体与附件清单；时间、状态和归属列不参与计算。
     */
    private String integrityHash;

    /** 完整性状态：VERIFIED/MISMATCH/UNKNOWN */
    private String integrityStatus;

    /** RFC 3161 时间戳状态：VERIFIED/NOT_CONFIGURED/UNAVAILABLE/UNTRUSTED/FAILED/DISABLED */
    private String tsaStatus;

    private String tsaSerialNumber;

    private LocalDateTime tsaIssuedAt;

    @JsonIgnore
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private byte[] tsaToken;

    private String tsaMessage;

    /** PDF/OFD 验签状态：PASS/WARN/FAIL/DISABLED */
    private String signatureStatus;

    private String signatureMessage;

    /**
     * 归档状态（流程轴）：PENDING/ARCHIVING/ARCHIVED/DISPOSED。
     *
     * <p>本列是<b>归档结论的唯一真相源</b>，参与业务判定的读点包括：档案列表/检索筛选（{@code ArchiveService.page/search}）、
     * 统计（{@code getArchiveStats}）、到期预警（{@code ArchiveExpireJob}）、
     * 单据全链路联查（{@code BillTraceChainController}）、执行归档的状态机强制校验（{@code ArchiveService.archive}）。
     */
    private String archiveStatus;

    /** 密级：PUBLIC / INTERNAL / CONFIDENTIAL / SECRET，历史数据默认 INTERNAL。读侧按用户密级过滤。 */
    private String securityLevel;

    /** 长期保存执行状态：NONE 未执行 / PRESERVED 已执行 / FAILED 检查未通过 */
    private String preservationStatus;

    /** 最近一次完整性巡检时间 */
    private LocalDateTime lastIntegrityAt;

    /** 归档时间 */
    private LocalDateTime archivedAt;

    /** 销毁时间 */
    private LocalDateTime destroyedAt;
    /**
     * 保管处置状态：FILED已归档在架/EXPIRED到期/DESTROYED已销毁。
     *
     * <p>本列是 {@code archiveStatus} 的冗余镜像，不承载业务判定，
     * 取值一律由 {@code ArchiveService.dispositionOf(archiveStatus)} 派生后同源回写：
     * <pre>
     *   PENDING / ARCHIVING / ARCHIVED → FILED （案卷已登记在架）
     *   DISPOSED → DESTROYED （已销毁）
     *   EXPIRED → 预留，现无写入方（到期预警只发站内信不改列）
     * </pre>
     *
     * <p><b>同源约束</b>：两列取值必须与 {@code archiveStatus} 的映射一致。
     * {@code ArchiveService.dispositionOf} 是唯一映射入口；销毁结论仅在
     * {@code ArchiveDestroyService.executeDestroy} 落地时写入，避免到期复验把待执行档案误判为已销毁。</p>
     */
    private String status;
    private String remark;

    /**
     * 所属档案盒 ID（指向 {@code ar_archive_box.id}）。
     *
     * <p>本列与 {@code ar_archive_box}、{@code ar_shelf} 共同构成实体取件路径：
     * <pre>
     *   凭证 → 档案卷(op_archive.box_id) → 档案盒(ar_archive_box.shelf_code) → 库位(ar_shelf.shelf_code)
     * </pre>
     * 电子卷（carrier_type=ELECTRONIC）无实体件，本列可空。
     */
    @TableField("box_id")
    private Long boxId;

    /**
     * 实物位置读侧补充（零 DDL），由 {@code ShelfService.fillArchiveLocations} 批量回填。
     * {@code shelfCode} 只取真实库位 {@code ar_shelf.shelf_code}，不以 {@code paperLocation} 冒充。
     */
    @TableField(exist = false)
    private Long shelfId;

    @TableField(exist = false)
    private String shelfCode;

    @TableField(exist = false)
    private String boxNo;

    /** 读侧补充：盒内清单中的载体件ID（纸质副本行才有值，零 DDL）。 */
    @TableField(exist = false)
    private Long carrierId;

    /** 读侧补充：载体角色 ORIGINAL / PRINT_COPY（纸质副本行才有值，零 DDL）。 */
    @TableField(exist = false)
    private String carrierRole;

    @TableField(exist = false)
    private String areaName;

    @TableField(exist = false)
    private Integer rowNo;

    @TableField(exist = false)
    private Integer colNo;

    @TableField(exist = false)
    private Integer layerNo;

    /**
     * 归档方案编号：对应 {@code ar_archive_rule} 的编号规则，用于直接核对归档标准；空表示默认规则。
     */
    @TableField("scheme_no")
    private String schemeNo;

    /**
     * 生命周期阶段：SUBMITTED/SORTED/ARCHIVING/SHELVED/IN_USE/DISPOSING/DISPOSED。
     * 与 {@code archive_status} 双轴并存，由生命周期服务及归档兼容路径同步维护。
     */
    private String lifecycleStage;

    /** 归档政策模式（79号令）：LEGACY_PAPER/ELECTRONIC_ONLY/DUAL/PAPER */
    private String policyMode;

    /** 分册数 */
    private Integer fascicleCount;

    /** 实物入柜时间 */
    private LocalDateTime shelvedAt;

    /** 最近一次实物交接单ID */
    private Long lastHandoverId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;

    /**
     * 卷内件数（读侧补充，零 DDL，与 {@code OpArchive#billNo}／{@code archiveProcInstId} 同法）：
     * 由 {@code ArchiveService.fillItemCount} 在分页/列表端点上<b>一次批量</b>按卷聚合出来。
     * 界面据此把"0 件的卷"标出来并禁用【执行归档】——后端入口闸也会拦，但不要让人撞了才知道。
     */
    @TableField(exist = false)
    private Integer itemCount;
}
