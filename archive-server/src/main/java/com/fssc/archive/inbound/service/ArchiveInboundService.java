package com.fssc.archive.inbound.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.inbound.dto.InboundSubmissionRequest;
import com.fssc.archive.lifecycle.entity.ArInboundChannel;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.mapper.ArInboundChannelMapper;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;
import com.fssc.archive.lifecycle.service.ArchiveLifecycleService;
import com.fssc.archive.lifecycle.service.ArchivePolicyService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 外部业务系统推送受理服务 —— 生命周期「收集」阶段的入站半边。
 *
 * <p>推送成功只落 {@code ar_submission(RECEIVED)}，<b>不等于归档完成</b>；
 * 后续由 {@code ArchiveIntakeService.convertToArchive()} 与前五个 FM1 来源走完全相同的流水线。
 * 外部系统通过 {@code /api/inbound/submission/{externalKey}} 可查到当前生命周期阶段，
 * 这是"业务融合"而不是"扔个文件进库"。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveInboundService {

    private final ArInboundChannelMapper channelMapper;
    private final ArSubmissionMapper submissionMapper;
    private final ArchivePolicyService policyService;
    private final ArchiveLifecycleService lifecycleService;
    private final InboundSignatureVerifier verifier;
    private final ObjectMapper objectMapper;

    /** 允许的来源类型白名单（FM1-1~FM1-6 + INBOUND） */
    public static final List<String> ALLOWED_SOURCES = List.of(
            "FM1_1", "FM1_2", "FM1_3", "FM1_4", "FM1_5", "FM1_6", "INBOUND");

    /**
     * 验签 + 通道鉴权，返回通道绑定租户（tenantId 只来自通道配置，绝不读请求头）。
     */
    public ArInboundChannel authenticate(String channelCode, String ts, String sig,
                                         String method, String path, String rawBody) {
        if (channelCode == null || channelCode.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "缺少通道编码");
        }
        // 入站是匿名的、TenantContext 尚未建立 —— 忽略租户过滤按通道编码全局查，
        // 查到后 tenantId 由通道配置决定（这是入站唯一可信租户来源）。
        final ArInboundChannel[] holder = new ArInboundChannel[1];
        TenantContext.runIgnoreTenant(() -> holder[0] = ArchiveDatabaseDialect.selectFirst(channelMapper,
                Wrappers.<ArInboundChannel>lambdaQuery()
                        .eq(ArInboundChannel::getChannelCode, channelCode)
                        .eq(ArInboundChannel::getDelFlag, 0)));
        ArInboundChannel ch = holder[0];
        if (ch == null || ch.getEnabled() == null || ch.getEnabled() != 1) {
            log.warn("[入站推送] 通道不存在或已停用 channel={}", channelCode);
            throw new BizException(ErrorCode.UNAUTHORIZED, "通道不存在或已停用");
        }
        String err = verifier.verify(ch.getSecretHash(), ts, sig, channelCode, method, path,
                rawBody, System.currentTimeMillis() / 1000,
                ch.getMaxSkewSeconds() == null ? 300 : ch.getMaxSkewSeconds());
        if (err != null) {
            boolean tsErr = err.startsWith("ts|");
            log.warn("[入站推送] 验签失败 channel={} reason={}", channelCode, err);
            throw new BizException(tsErr ? ErrorCode.PARAM_INVALID : ErrorCode.UNAUTHORIZED, err);
        }
        return ch;
    }

    /**
     * 受理一条推送（幂等）。
     *
     * @param ch      已验签通道
     * @param request 推送内容
     * @return 提交单 ID；同 external_key 重推返回既有 ID（不重复建单）
     */
    @Transactional(rollbackFor = Exception.class)
    public Long receive(ArInboundChannel ch, InboundSubmissionRequest request) {
        String source = request.getSourceType();
        if (source == null || !ALLOWED_SOURCES.contains(source)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "来源类型非法：" + source);
        }
        // 通道级来源白名单
        String allowed = ch.getAllowedSourceTypes();
        if (allowed != null && !allowed.isBlank()
                && !List.of(allowed.split(",")).contains(source)) {
            throw new BizException(ErrorCode.FORBIDDEN, "通道 " + ch.getChannelCode() + " 不允许来源 " + source);
        }
        String extKey = request.getExternalKey();
        if (extKey == null || extKey.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺外部幂等键 externalKey");
        }

        // 幂等：同 (tenant, source, externalKey) 已存在 → 原单返回
        ArSubmission exist = ArchiveDatabaseDialect.selectFirst(submissionMapper,
                Wrappers.<ArSubmission>lambdaQuery()
                        .eq(ArSubmission::getSourceType, source)
                        .eq(ArSubmission::getExternalKey, extKey));
        if (exist != null) {
            log.info("[入站推送] 幂等命中 submission={} externalKey={}", exist.getId(), extKey);
            if ("RECEIVED".equals(exist.getStatus()) && request.getFiles() != null) {
                // 未转换的提交单允许更新文件清单（重推补件）
                exist.setFileManifest(toJson(request.getFiles()));
                submissionMapper.updateById(exist);
            }
            return exist.getId();
        }

        ArSubmission s = new ArSubmission();
        s.setSubmissionNo(nextSubmissionNo());
        s.setSourceType(source);
        s.setExternalKey(extKey);
        s.setChannelCode(ch.getChannelCode());
        s.setBizType(request.getBizType());
        s.setBizId(request.getBizId());
        s.setBizNo(request.getBizNo());
        s.setTitle(request.getTitle());
        s.setArchiveYear(request.getArchiveYear());
        s.setCarrierType(request.getCarrierType() == null ? "PAPER" : request.getCarrierType());
        s.setRetentionYears(policyService == null ? 30 : 30);
        s.setSubmitterId(request.getSubmitterId());
        s.setSubmittedAt(LocalDateTime.now());
        s.setFileManifest(toJson(request.getFiles()));
        s.setStatus("RECEIVED");
        submissionMapper.insert(s);

        // 政策判定：在收集阶段就做，供后续 SORTED 守卫使用
        ArchivePolicyService.PolicyDecision decision = policyService.decide(
                request.getArchiveYear(), s.getCarrierType(),
                Boolean.TRUE.equals(request.getSourceReliable()),
                Boolean.TRUE.equals(request.getProcessCompliant()),
                Boolean.TRUE.equals(request.getElementsComplete()),
                Boolean.TRUE.equals(request.getTamperProof()),
                Boolean.TRUE.equals(request.getFullYearStart()),
                s.getId(), null);
        s.setPolicyMode(decision.mode);
        s.setPolicyCheckedAt(LocalDateTime.now());
        s.setRetentionYears(decision.retentionYears);
        submissionMapper.updateById(s);

        log.info("[入站推送] 受理成功 submission={} source={} externalKey={} policy={}",
                s.getId(), source, extKey, decision.mode);
        return s.getId();
    }

    /** 回执：外部系统查推送处理状态与生命周期阶段。 */
    public java.util.Map<String, Object> receipt(String channelCode, String externalKey) {
        ArSubmission s = ArchiveDatabaseDialect.selectFirst(submissionMapper,
                Wrappers.<ArSubmission>lambdaQuery()
                        .eq(ArSubmission::getExternalKey, externalKey)
                        .eq(ArSubmission::getChannelCode, channelCode));
        if (s == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提交单不存在：" + externalKey);
        }
        java.util.Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("submissionId", s.getId());
        r.put("submissionNo", s.getSubmissionNo());
        r.put("externalKey", s.getExternalKey());
        r.put("sourceType", s.getSourceType());
        r.put("status", s.getStatus());
        r.put("policyMode", s.getPolicyMode());
        r.put("archiveId", s.getArchiveId());
        r.put("lifecycleStage", s.getLifecycleStage());
        r.put("returnReason", s.getReturnReason());
        r.put("submittedAt", s.getSubmittedAt());
        return r;
    }

    /** 分页列出通道推送记录。 */
    public com.fssc.archive.common.core.PageResult<ArSubmission> page(Long pageNum, Long pageSize, String status) {
        long pn = pageNum == null || pageNum < 1 ? 1 : pageNum;
        long ps = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 200);
        LambdaQueryWrapper<ArSubmission> qw = Wrappers.<ArSubmission>lambdaQuery()
                .isNotNull(ArSubmission::getChannelCode);
        if (status != null && !status.isBlank()) {
            qw.eq(ArSubmission::getStatus, status);
        }
        qw.orderByDesc(ArSubmission::getId);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<ArSubmission> p =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(pn, ps);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<ArSubmission> result =
                submissionMapper.selectPage(p, qw);
        return com.fssc.archive.common.core.PageResult.of(result.getRecords(),
                result.getTotal(), pn, ps);
    }

    private String nextSubmissionNo() {
        String yyyy = String.valueOf(java.time.LocalDate.now().getYear());
        long c = submissionMapper.selectCount(Wrappers.<ArSubmission>lambdaQuery()
                .likeRight(ArSubmission::getSubmissionNo, "SUB" + yyyy));
        return String.format("SUB%s%05d", yyyy, c + 1);
    }

    private String toJson(Object o) {
        if (o == null) return null;
        try {
            return objectMapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件清单序列化失败");
        }
    }

    /** 生成通道密钥 hash（管理端下发时用，明文只返回一次）。 */
    public static String hashSecret(String plain) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(plain.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 生成随机密钥（32 字节 → 64 hex）。 */
    public static String randomSecret() {
        byte[] b = new byte[32];
        new java.security.SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }
}
