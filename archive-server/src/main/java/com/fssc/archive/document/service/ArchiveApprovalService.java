package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveApproval;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArchiveApprovalMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.facade.ArchiveFacade;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.sys.SysAdminService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 归档审批（本机审批 + 外部流程回调幂等）。
 *
 * <p><b>为什么需要本机审批</b>：归档定稿的唯一动作是「审批通过」，此前这一步只在会计系统 FSSC
 * 的 FM_ARCHIVE 待办里存在；现场集成模式为 stub 或会计系统不可达时，卷会永久停在
 * {@code ARCHIVING}，本系统既看不到依据也给不出结论。</p>
 *
 * <p><b>约束（不可放宽）</b>：
 * <ol>
 *   <li>审批人必须是登录态本人（不接收请求体里的 approverId，不能把签署记到别人名下）；</li>
 *   <li>归档发起人不得审批自己发起的卷（职责分离，与调阅、销毁同一把尺）；</li>
 *   <li>驳回必须写意见（≥5 字）——只有结论没有依据的审批留痕无法支撑事后复核；</li>
 *   <li>通过前先跑一遍归档完整性/内容物校验，不通过就拦在审批入口，不把「永远定不了的稿」推给审批人；</li>
 *   <li>结论只落到一张单（ar_archive_approval），本机与外部回调谁先定论谁生效，后到按重复回调忽略。</li>
 * </ol>
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveApprovalService {

    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String REJECTED = "REJECTED";

    private final ArchiveApprovalMapper approvalMapper;
    private final OpArchiveMapper archiveMapper;
    /** 定稿/回退的唯一入口（本机审批与外部回调都必须经它，不得另写一套归档状态改写） */
    private final ArchiveFacade archiveFacade;
    private final ArchiveApprovalMode mode;
    private final SysAdminService sysAdminService;
    private final AccountingSystemPort accounting;
    private final ObjectMapper objectMapper;

    /** 待办/审批列表：status 为空取全部，按创建时间倒序 */
    public List<ArchiveApproval> list(String status) {
        LambdaQueryWrapper<ArchiveApproval> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(ArchiveApproval::getStatus, status.trim().toUpperCase());
        }
        qw.orderByDesc(ArchiveApproval::getCreateTime).orderByDesc(ArchiveApproval::getId);
        List<ArchiveApproval> rows = approvalMapper.selectList(qw);
        fillDisplay(rows);
        return rows;
    }

    public ArchiveApproval getById(Long id) {
        ArchiveApproval row = approvalMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "归档审批单不存在: " + id);
        }
        fillDisplay(List.of(row));
        return row;
    }

    /** 某卷最新一轮审批单（没有则为 null）：归档整理页据此显示审批状态与按钮 */
    public ArchiveApproval latestByArchive(Long archiveId) {
        if (archiveId == null) {
            return null;
        }
        ArchiveApproval row = ArchiveDatabaseDialect.selectFirst(approvalMapper,
                new LambdaQueryWrapper<ArchiveApproval>()
                        .eq(ArchiveApproval::getArchiveId, archiveId)
                        .orderByDesc(ArchiveApproval::getRoundNo)
                        .orderByDesc(ArchiveApproval::getId));
        if (row == null) {
            return null;
        }
        fillDisplay(List.of(row));
        return row;
    }

    /** 某卷全部审批轮次（倒序），用于展示历史 */
    public List<ArchiveApproval> history(Long archiveId) {
        List<ArchiveApproval> rows = approvalMapper.selectList(new LambdaQueryWrapper<ArchiveApproval>()
                .eq(ArchiveApproval::getArchiveId, archiveId)
                .orderByDesc(ArchiveApproval::getRoundNo));
        fillDisplay(rows);
        return rows;
    }

    /**
     * 本机审批签署：通过＝定稿归档，驳回＝退回待归档。
     *
     * <p>全部校验在写任何行之前完成，任何一条不满足都抛 400，审批单保持 PENDING，
     * 不产生「单子批了、卷没动」或反过来的中间态。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public ArchiveApproval decide(Long approvalId, boolean approved, String remark) {
        if (!mode.localEnabled()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "当前归档审批由会计系统（FSSC）办理（archive.approval.mode=" + mode.value() + "），本系统不提供签署入口");
        }
        LoginUser user = UserContext.getRequired();
        ArchiveApproval round = approvalMapper.selectById(approvalId);
        if (round == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "归档审批单不存在: " + approvalId);
        }
        if (!PENDING.equals(round.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "该归档审批单已结束（" + statusLabel(round.getStatus()) + "），不可重复签署");
        }
        OpArchive archive = archiveMapper.selectById(round.getArchiveId());
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审批单对应的案卷不存在: " + round.getArchiveId());
        }
        String no = archive.getArchiveNo() == null ? ("#" + archive.getId()) : archive.getArchiveNo();
        if (!"ARCHIVING".equals(archive.getArchiveStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "案卷 " + no + " 当前不在归档审批中（状态 " + archive.getArchiveStatus()
                            + "），请刷新后核对；归档审批只对「归档中」的卷有效");
        }
        Long approverId = user.getUserId();
        // 职责分离：立卷人不得审批自己发起的卷（本机模式没有流程引擎兜底，只能在这里挡）
        Long applicantId = round.getApplicantId() != null ? round.getApplicantId() : archive.getFilingUserId();
        if (applicantId != null && applicantId.equals(approverId)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "归档审批人不能是发起归档的本人（立卷人），请由他人复核");
        }
        String opinion = remark == null ? null : remark.trim();
        if (opinion != null && opinion.length() > 500) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审批意见不能超过 500 字");
        }
        if (!approved && (opinion == null || opinion.length() < 5)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "驳回归档必须填写驳回原因（至少 5 个字），便于立卷人整改");
        }
        // 通过前先跑定稿判据：完整性快照对不上/卷内件不齐时拦在审批入口，
        // 与 ArchiveFacade#handleArchiveApproval 的定稿判据同源（ArchiveService.preArchiveFailures）。
        if (approved) {
            List<String> failures = archiveFacade.preArchiveFailures(archive.getId());
            if (!failures.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "案卷 " + no + " 归档条件未满足，不能通过审批：" + String.join("；", failures));
            }
        }
        archiveFacade.handleArchiveApproval(archive.getId(), approved);
        OpArchive after = archiveMapper.selectOne(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getId, archive.getId()));
        boolean settled = after != null && (approved
                ? "ARCHIVED".equals(after.getArchiveStatus())
                : "PENDING".equals(after.getArchiveStatus()));
        if (!settled) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "案卷 " + no + " 归档结论未落库（当前状态 "
                            + (after == null ? "未知" : after.getArchiveStatus()) + "），本次签署已取消，请稍后重试");
        }
        String before = json(Map.<String, Object>of("status", PENDING));
        round.setStatus(approved ? APPROVED : REJECTED);
        round.setApproverId(approverId);
        round.setApproverName(displayName(approverId, user));
        round.setDecidedAt(LocalDateTime.now());
        round.setSource("LOCAL");
        round.setRemark(opinion);
        approvalMapper.updateById(round);
        accounting.recordAudit(TenantContext.getTenantId(), "FM_ARCHIVE", archive.getId(), archive.getArchiveNo(),
                "ar_archive_approval", String.valueOf(round.getId()), "UPDATE",
                before, json(Map.<String, Object>of("status", round.getStatus(), "source", "LOCAL")),
                approved ? "本机归档审批通过（第 " + round.getRoundNo() + " 轮），案卷定稿归档"
                        : "本机归档审批驳回（第 " + round.getRoundNo() + " 轮）：" + opinion);
        log.info("归档审批本机签署: approvalId={}, archiveId={}, approved={}, approverId={}, round={}",
                round.getId(), archive.getId(), approved, approverId, round.getRoundNo());
        fillDisplay(List.of(round));
        return round;
    }

    /**
     * 外部会计系统流程回调（FM_ARCHIVE）收尾。
     *
     * <p><b>幂等</b>：审批单若已由本机或前一次回调定论，按「重复回调已忽略」返回，
     * 不再重放归档状态改写——重放会把已驳回的卷再批一次，或把已定稿的卷再写一遍
     * （且外部回调没有操作人上下文，重放等于用系统身份改业务事实）。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleExternalCallback(Long archiveId, boolean approved, Long endOperUserId) {
        ArchiveApproval round = latestRound(archiveId);
        if (round != null && !PENDING.equals(round.getStatus())) {
            log.info("[流程回调] 案卷 {} 第 {} 轮审批单已由 {} 于 {} 定论（{}），重复回调已忽略",
                    archiveId, round.getRoundNo(), round.getApproverName(),
                    round.getDecidedAt(), round.getStatus());
            return;
        }
        archiveFacade.handleArchiveApproval(archiveId, approved);
        if (round == null) {
            // 历史卷没有审批单（升级前就在途）：结论仍按原逻辑落，不补单也不伪造审批人
            log.info("[流程回调] 案卷 {} 无本机审批单，按兼容口径直接收尾", archiveId);
            return;
        }
        OpArchive after = archiveMapper.selectById(archiveId);
        boolean settled = after != null && (approved
                ? "ARCHIVED".equals(after.getArchiveStatus())
                : "PENDING".equals(after.getArchiveStatus()));
        if (!settled) {
            // 完整性校验未通过等情形：保持待办，不把「未定稿」记成「已通过」
            log.warn("[流程回调] 案卷 {} 回调未定稿（当前状态 {}），审批单保持待办",
                    archiveId, after == null ? "未知" : after.getArchiveStatus());
            return;
        }
        round.setStatus(approved ? APPROVED : REJECTED);
        round.setApproverId(endOperUserId);
        round.setApproverName(displayName(endOperUserId, null));
        round.setDecidedAt(LocalDateTime.now());
        round.setSource("FSSC");
        round.setRemark(approved ? "会计系统 FM_ARCHIVE 终审通过" : "会计系统 FM_ARCHIVE 终审驳回");
        approvalMapper.updateById(round);
        log.info("[流程回调] 案卷 {} 第 {} 轮审批结论已落单: {}", archiveId, round.getRoundNo(), round.getStatus());
    }

    /** 最近一轮审批单（回调幂等的判据） */
    private ArchiveApproval latestRound(Long archiveId) {
        if (archiveId == null) {
            return null;
        }
        return ArchiveDatabaseDialect.selectFirst(approvalMapper,
                new LambdaQueryWrapper<ArchiveApproval>()
                        .eq(ArchiveApproval::getArchiveId, archiveId)
                        .orderByDesc(ArchiveApproval::getRoundNo)
                        .orderByDesc(ArchiveApproval::getId));
    }

    /** 补案卷要素、人员姓名与「当前登录人能否签署」 */
    private void fillDisplay(List<ArchiveApproval> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Set<Long> archiveIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (ArchiveApproval row : rows) {
            if (row.getArchiveId() != null) archiveIds.add(row.getArchiveId());
            if (row.getApplicantId() != null) userIds.add(row.getApplicantId());
            if (row.getApproverId() != null) userIds.add(row.getApproverId());
        }
        Map<Long, OpArchive> archives = new LinkedHashMap<>();
        if (!archiveIds.isEmpty()) {
            for (OpArchive a : archiveMapper.selectBatchIds(archiveIds)) {
                archives.put(a.getId(), a);
            }
        }
        Map<Long, String> names = new LinkedHashMap<>();
        if (!userIds.isEmpty()) {
            names.putAll(sysAdminService.displayNames(userIds));
            for (Long id : userIds) {
                if (!names.containsKey(id)) {
                    String name = accounting.resolveUserName(TenantContext.getTenantId(), id);
                    if (name != null && !name.isBlank()) {
                        names.put(id, name);
                    }
                }
            }
        }
        LoginUser user = UserContext.get();
        Long me = user == null ? null : user.getUserId();
        boolean local = mode.localEnabled();
        for (ArchiveApproval row : rows) {
            OpArchive a = archives.get(row.getArchiveId());
            if (a != null) {
                row.setArchiveNo(a.getArchiveNo());
                row.setArchiveTitle(a.getTitle());
                row.setArchiveType(a.getArchiveType());
                row.setCarrierType(a.getCarrierType());
            }
            if (row.getApplicantId() != null) {
                row.setApplicantName(names.get(row.getApplicantId()));
            }
            if (row.getApproverName() == null && row.getApproverId() != null) {
                row.setApproverName(names.get(row.getApproverId()));
            }
            Long applicant = row.getApplicantId() != null ? row.getApplicantId()
                    : (a == null ? null : a.getFilingUserId());
            row.setCanDecide(Boolean.valueOf(local && PENDING.equals(row.getStatus())
                    && me != null && (applicant == null || !applicant.equals(me))
                    && a != null && "ARCHIVING".equals(a.getArchiveStatus())));
            row.setDecideBlockedReason(blockedReason(local, row, a, me, applicant));
        }
    }

    /** 不可签署的具体原因：前端只负责展示，措辞不在前端各写一套 */
    private static String blockedReason(boolean local, ArchiveApproval row, OpArchive archive, Long me, Long applicant) {
        if (!local) {
            return "当前归档审批由会计系统（FSSC）办理，本系统只读";
        }
        if (!PENDING.equals(row.getStatus())) {
            return null;
        }
        if (archive == null) {
            return "审批单对应的案卷不存在，请联系档案管理员核对";
        }
        if (!"ARCHIVING".equals(archive.getArchiveStatus())) {
            return "案卷当前不在归档审批中，请刷新后核对";
        }
        if (me == null) {
            return "未获取到登录身份，请重新登录后再审批";
        }
        if (applicant != null && applicant.equals(me)) {
            return "归档审批人不能是发起归档的本人（立卷人），请由他人复核";
        }
        return null;
    }

    private String displayName(Long userId, LoginUser self) {
        if (self != null && userId != null && userId.equals(self.getUserId())
                && self.getRealName() != null && !self.getRealName().isBlank()) {
            return self.getRealName();
        }
        if (userId == null) {
            return null;
        }
        String name = sysAdminService.displayNames(List.of(userId)).get(userId);
        if (name == null || name.isBlank()) {
            name = accounting.resolveUserName(TenantContext.getTenantId(), userId);
        }
        return name;
    }

    private static String statusLabel(String status) {
        if (APPROVED.equals(status)) return "已通过";
        if (REJECTED.equals(status)) return "已驳回";
        return status;
    }

    private String json(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }
}
