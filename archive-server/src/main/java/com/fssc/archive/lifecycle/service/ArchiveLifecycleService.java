package com.fssc.archive.lifecycle.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAccessLog;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveAccessLogMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArFascicle;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.entity.ArPolicyCheck;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArFascicleMapper;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.lifecycle.mapper.ArPolicyCheckMapper;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 档案生命周期状态机 —— 27 项需求的统一融合器。
 *
 * <p>设计文档：{@code docs/归档生命周期融合设计.md} 第三章。
 *
 * <p><b>为什么需要它</b>：现有 {@code archive_status} 只有 4 个值（PENDING/ARCHIVING/ARCHIVED/DISPOSED），
 * 无法表达「已提交未整理 / 已分册未归档 / 已入柜 / 在借出中 / 监销中」这些中间态；
 * 若每项需求各写一列状态，状态之间就会互相矛盾（典型：借阅中的卷被执行销毁）。
 * 本服务把<b>所有阶段跃迁</b>收到一个入口，内置合法迁移矩阵与守卫；
 * 阶段变更落 {@code log.info}，Controller 入口以 {@code @OperLog} 进操作审计链，
 * 政策判定留痕由 {@link #recordPolicyCheck} 写 {@code ar_policy_check}。
 *
 * <p><b>双轴不冲突</b>：{@code archive_status} 是原有归档结论轴（保持兼容），
 * {@code lifecycle_stage} 是新增的生命周期轴。两者用 {@link #syncArchiveStatus(OpArchive, String)} 同源派生。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveLifecycleService {

    /** 生命周期阶段常量 */
    public static final String SUBMITTED = "SUBMITTED";
    public static final String SORTED = "SORTED";
    public static final String ARCHIVING = "ARCHIVING";
    public static final String SHELVED = "SHELVED";
    public static final String IN_USE = "IN_USE";
    public static final String DISPOSING = "DISPOSING";
    public static final String DISPOSED = "DISPOSED";

    /** 政策模式常量（79号令） */
    public static final String LEGACY_PAPER = "LEGACY_PAPER";
    public static final String ELECTRONIC_ONLY = "ELECTRONIC_ONLY";
    public static final String DUAL = "DUAL";
    public static final String PAPER = "PAPER";

    private static final Set<String> STAGES = Set.of(
            SUBMITTED, SORTED, ARCHIVING, SHELVED, IN_USE, DISPOSING, DISPOSED);

    /** 合法迁移矩阵：key=当前阶段，value=允许的目标阶段集合 */
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            SUBMITTED, Set.of(SORTED),
            SORTED, Set.of(ARCHIVING, SUBMITTED),
            ARCHIVING, Set.of(SHELVED, SORTED),
            SHELVED, Set.of(IN_USE, DISPOSING),
            IN_USE, Set.of(SHELVED, DISPOSING),
            DISPOSING, Set.of(DISPOSED, SHELVED),
            DISPOSED, Set.of());

    private final OpArchiveMapper archiveMapper;
    private final ArSubmissionMapper submissionMapper;
    private final ArFascicleMapper fascicleMapper;
    private final ArHandoverMapper handoverMapper;
    private final ArPolicyCheckMapper policyCheckMapper;
    private final ArchiveAccessLogMapper accessLogMapper;
    private final ArchiveCarrierService carrierService;

    /** 校验阶段值合法性。 */
    public static String assertStage(String stage) {
        if (stage == null || !STAGES.contains(stage)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "生命周期阶段非法：" + stage);
        }
        return stage;
    }

    /**
     * 推进档案到目标阶段（唯一入口）。
     *
     * <p>做四件事：① 合法迁移校验 ② 阶段守卫 ③ 双轴同源回写 ④ 政策留痕。
     * 所有业务动作（分册、归档、装盒、借阅、销毁）都必须经此方法改阶段，
     * 禁止各处直接 {@code setLifecycleStage}。
     *
     * @param archiveId 档案卷 ID
     * @param target    目标阶段
     * @param reason    跃迁原因（留痕用）
     */
    @Transactional
    public void advance(Long archiveId, String target, String reason) {
        assertStage(target);
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + archiveId);
        }
        String current = archive.getLifecycleStage() == null ? SUBMITTED : archive.getLifecycleStage();
        if (current.equals(target)) {
            return; // 幂等：同阶段重复推进不做任何事
        }
        Set<String> allowed = TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "非法阶段跃迁：" + current + " → " + target + "（允许：" + allowed + "）");
        }
        guard(archive, current, target);
        archive.setLifecycleStage(target);
        syncArchiveStatus(archive, target);
        archiveMapper.updateById(archive);
        // 销毁是卷级终态：同事务内回收纸质载体盒位、冻结电子载体（登记信息保留供审计）。
        if (DISPOSED.equals(target)) {
            carrierService.disposeAll(archiveId, reason);
        }
        log.info("[生命周期] 档案 {} {} → {}，原因={}", archive.getArchiveNo(), current, target, reason);
    }

    /**
     * 进入归档审批（ARCHIVING）的公共守卫：纸质卷必须已分册且全部分册已封册；电子卷免检。
     *
     * <p><b>两条归档入口共用这一把尺</b>：
     * <ul>
     *   <li>生命周期工作台 {@code advance(ARCHIVING)}（经 {@link #guard} 调用）；</li>
     *   <li>归档整理页【执行归档】{@code ArchiveService.archive()} —— 该方法自行写阶段列，
     *       必须显式调用本方法，否则会绕过封册校验。</li>
     * </ul>
     */
    public void assertArchivable(OpArchive archive) {
        if (archive == null || "ELECTRONIC".equals(archive.getCarrierType())) {
            return;
        }
        Long total = fascicleMapper.selectCount(Wrappers.<ArFascicle>lambdaQuery()
                .eq(ArFascicle::getArchiveId, archive.getId()));
        if (total == null || total == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "纸质档案尚未分册，不得提交归档审批");
        }
        Long sealed = fascicleMapper.selectCount(Wrappers.<ArFascicle>lambdaQuery()
                .eq(ArFascicle::getArchiveId, archive.getId())
                .eq(ArFascicle::getSealed, 1));
        if (sealed == null || sealed < total) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "纸质档案尚有分册未装订封册，不得提交归档审批");
        }
    }

    /**
     * 阶段守卫：把"业务上不该发生"的跃迁挡在前面。
     * 这些判据来自现有各 Service 的入口闸，集中到这里避免各写一套还互相矛盾。
     */
    private void guard(OpArchive archive, String current, String target) {
        switch (target) {
            case SORTED -> {
                // 政策判定有两条合法来源：
                // ① 入站提交单转卷：submission 上必须有 policy_checked_at；
                // ② 手工立卷：没有 submission，createManualArchive 已在 op_archive.policy_mode 落结论。
                // 旧守卫只认 ①，导致【手动录入】建的 S-P1/S-E1 永远点不了【完成整理】。
                Long subCount = submissionMapper.selectCount(Wrappers.<ArSubmission>lambdaQuery()
                        .eq(ArSubmission::getArchiveId, archive.getId())
                        .eq(ArSubmission::getStatus, "CONVERTED")
                        .isNotNull(ArSubmission::getPolicyCheckedAt));
                boolean submissionPolicyOk = subCount != null && subCount > 0;
                boolean archivePolicyOk = archive.getPolicyMode() != null && !archive.getPolicyMode().isBlank();
                if (!submissionPolicyOk && !archivePolicyOk) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "档案未经政策判定，不得进入整理阶段（79号令合规要求）");
                }
            }
            case ARCHIVING -> {
                assertArchivable(archive);
            }
            case SHELVED -> {
                // 审批前置：入柜/置为在架必须建立在归档审批通过之上（archive_status 由审批闭环置 ARCHIVED）。
                // 没有这道闸，ARCHIVING 阶段可借「分配盒位并入柜」把未审批的卷直接落 SHELVED，
                // syncArchiveStatus 随之把 archive_status 同步为 ARCHIVED —— 归档审批被整体绕过。
                if (!"ARCHIVED".equals(archive.getArchiveStatus())) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "档案归档审批尚未通过（当前归档状态：" + archive.getArchiveStatus()
                                    + "），不得入柜或置为在架");
                }
                // 入柜必须已有盒位（电子卷可免实体入柜，但阶段仍要记录）
                if ("PAPER".equals(archive.getCarrierType()) && archive.getBoxId() == null) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "纸质档案未装盒分配库位，不得置为在架");
                }
                if (archive.getShelvedAt() == null) {
                    archive.setShelvedAt(LocalDateTime.now());
                }
            }
            case IN_USE -> {
                // 借出中必须存在未完成的借阅交接单，逾期仍属于在途
                Long active = handoverMapper.selectCount(Wrappers.<ArHandover>lambdaQuery()
                        .eq(ArHandover::getArchiveId, archive.getId())
                        .eq(ArHandover::getAction, "BORROW")
                        .in(ArHandover::getStatus, List.of("APPROVED", "OVERDUE")));
                if (active == null || active == 0) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "无在途借阅交接单，不得置为利用中");
                }
            }
            case DISPOSING -> {
                // 销毁前必须无在途借阅、无未归还交接，逾期同样禁止销毁
                Long borrowed = handoverMapper.selectCount(Wrappers.<ArHandover>lambdaQuery()
                        .eq(ArHandover::getArchiveId, archive.getId())
                        .eq(ArHandover::getAction, "BORROW")
                        .in(ArHandover::getStatus, List.of("PENDING", "APPROVED", "OVERDUE")));
                if (borrowed != null && borrowed > 0) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "该档案尚有未归还的实物交接单，不得进入销毁");
                }
                Long pendingAccess = accessLogMapper.selectCount(Wrappers.<ArchiveAccessLog>lambdaQuery()
                        .eq(ArchiveAccessLog::getArchiveId, archive.getId())
                        .eq(ArchiveAccessLog::getApprovalStatus, "PENDING"));
                if (pendingAccess != null && pendingAccess > 0) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "该档案有在途调阅申请，不得销毁");
                }
            }
            case DISPOSED -> {
                if (!DISPOSING.equals(current)) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "仅监销阶段可置为已销毁");
                }
            }
            default -> { /* SORTED/SUBMITTED 退回无额外守卫 */ }
        }
    }

    /**
     * 双轴同源：生命周期阶段 → 归档结论轴（保持存量语义不变）。
     */
    private void syncArchiveStatus(OpArchive archive, String stage) {
        switch (stage) {
            case SUBMITTED -> archive.setArchiveStatus("PENDING");
            case SORTED -> archive.setArchiveStatus("PENDING");
            case ARCHIVING -> archive.setArchiveStatus("ARCHIVING");
            case SHELVED, IN_USE -> archive.setArchiveStatus("ARCHIVED");
            case DISPOSING -> archive.setArchiveStatus("ARCHIVED");
            case DISPOSED -> archive.setArchiveStatus("DISPOSED");
            default -> { }
        }
        // status 是 archive_status 的镜像列，沿用现有 dispositionOf 口径
        archive.setStatus("DISPOSED".equals(archive.getArchiveStatus()) ? "DESTROYED" : "FILED");
        // 归档结论首次成立时补定稿时间：年度报表/平均归档时长按 archived_at 统计，
        // 只在审批闭环写而漏了生命周期入口，会让"生命周期入柜"的卷在报表里凭空消失。
        if ("ARCHIVED".equals(archive.getArchiveStatus()) && archive.getArchivedAt() == null) {
            archive.setArchivedAt(LocalDateTime.now());
        }
    }

    /** 政策判定留痕（供 ArchivePolicyService 调用）。 */
    public void recordPolicyCheck(Long archiveId, Long submissionId, String ruleCode,
                                  boolean matched, String evidenceJson) {
        ArPolicyCheck row = new ArPolicyCheck();
        row.setArchiveId(archiveId);
        row.setSubmissionId(submissionId);
        row.setRuleCode(ruleCode);
        row.setMatched(matched ? 1 : 0);
        row.setEvidenceJson(evidenceJson);
        row.setCheckTime(LocalDateTime.now());
        policyCheckMapper.insert(row);
    }

    /** 查询档案当前阶段 + 允许的下一步，供前端步骤条渲染。 */
    public Map<String, Object> stageOf(Long archiveId) {
        OpArchive a = archiveMapper.selectById(archiveId);
        if (a == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案卷不存在：" + archiveId);
        }
        String current = a.getLifecycleStage() == null ? SUBMITTED : a.getLifecycleStage();
        return Map.of(
                "archiveId", archiveId,
                "stage", current,
                "stageLabel", stageLabel(current),
                "nextStages", TRANSITIONS.getOrDefault(current, Set.of()).stream().sorted().toList(),
                "policyMode", a.getPolicyMode() == null ? "" : a.getPolicyMode());
    }

    /** 阶段中文名：供业务提示复用（销毁等前置校验要告诉用户“卡在哪一步”，而不是状态机术语）。 */
    public static String stageLabel(String stage) {
        return switch (stage) {
            case SUBMITTED -> "已收集待整理";
            case SORTED -> "已整理待归档";
            case ARCHIVING -> "归档审批中";
            case SHELVED -> "已入柜在架";
            case IN_USE -> "利用中（借出/查阅）";
            case DISPOSING -> "销毁鉴定中";
            case DISPOSED -> "已销毁";
            default -> stage;
        };
    }

    /** 当前操作人 ID（无登录态时为 null，由调用方决定是否允许）。 */
    protected Long operatorId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }
}
