package com.fssc.archive.voucher.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.SourceAttachment;
import com.fssc.archive.integration.VoucherBrief;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.enums.StandardVoucherKind;
import com.fssc.archive.inbound.service.StandardVoucherService;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.voucher.dto.ArchiveTraceVO;
import com.fssc.archive.voucher.dto.StandardVoucherTraceVO;
import com.fssc.archive.voucher.dto.VoucherTraceVO;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 凭证穿透服务 —— 客户核心理念的落点。
 *
 * <p>客户诉求原文（转写整理）：
 * <blockquote>
 * "我的查找我一定是从凭证出发的，而不是从……查看到凭证，看到一个凭证发票号，然后我就去查发票，
 * 其实我真正的去电子档案系统去查发票，很难的。发票怎么来，肯定是通过电子凭证来，我会计凭证来。"
 * <br><br>
 * "政府会计、税务会计、审计，他不要在我档案室里面查，他在查，他就看我的电子凭证就好了，
 * 然后他需要看原始凭证的，再从我的快递系统直接关联到这个档案系统，然后货架号什么就出来了。"
 * </blockquote>
 *
 * <p><b>本服务提供的能力</b>：一次调用完成「凭证 → 原始凭证电子附件 → 档案信息（含货架号）」的
 * 完整下钻，外部角色（审计 / 税务 / 政府会计）据此<b>不必进档案室</b>，
 * 也不必先拿发票号去档案系统反查。
 *
 * <p><b>为什么不叫"档案查询"</b>：档案系统的业务入口只有一个——凭证。
 * 独立部署后档案库仍保留管理员维护端（{@code ArchiveController}），
 * 但那是档案员的案卷工作台，不是审计/税务的查档案入口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoucherTraceService {

    private final AccountingSystemPort accounting;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper archiveItemMapper;
    private final ShelfService shelfService;
    private final StandardVoucherService standardVoucherService;
    private final com.fssc.archive.document.service.ArchiveLocalFileService localFileService;
    /** 密级读侧过滤：穿透/调阅档案信息与附件同样受「用户密级 ≥ 档案密级」约束。 */
    private final com.fssc.archive.security.service.ArchiveSecurityLevelService securityLevelService;

    /**
     * 按凭证 ID 穿透。
     *
     * @param voucherId 凭证 ID
     * @return 穿透结果；凭证在会计系统不存在时返回 null
     */
    @Transactional(readOnly = true)
    public VoucherTraceVO traceByVoucherId(Long voucherId) {
        Long tenantId = TenantContext.getTenantId();
        // 负值 ID 是本地卷回退分支的合成凭证号（见 buildFromLocalArchive），
        // 取证包 traceBatch 用它回填本地档案链路，不查会计系统。
        if (voucherId != null && voucherId < 0) {
            OpArchive local = archiveMapper.selectById(-voucherId);
            if (local == null) {
                return null;
            }
            String bizNo = local.getRefNo() != null && !local.getRefNo().isBlank()
                    ? local.getRefNo() : local.getArchiveNo();
            return assembleLocalArchive(tenantId, local, bizNo);
        }
        VoucherBrief brief = accounting.findVoucherById(tenantId, voucherId);
        if (brief == null) {
            return null;
        }
        return build(tenantId, brief);
    }

    /**
     * 按凭证号穿透（审计手上只有凭证号时的入口）。
     *
     * @param voucherNo 凭证号
     * @return 穿透结果；查不到返回 null
     */
    @Transactional(readOnly = true)
    public VoucherTraceVO traceByVoucherNo(String voucherNo) {
        if (voucherNo == null || voucherNo.isBlank()) {
            return null;
        }
        Long tenantId = TenantContext.getTenantId();
        VoucherBrief brief = accounting.findVoucherByNo(tenantId, voucherNo);
        if (brief != null) {
            return build(tenantId, brief);
        }
        // 会计系统无此凭证时，回退到本地档案：手工录入卷的卷内件业务编号
        // （S-P1-B1 / S-P2-B1 等）按手册 A4 就是穿透入口，但会计凭证表里并没有
        // 这个号，stub 环境恰好把它当凭证号才"通"。接真实 FSSC 后必须按业务编号
        // 反查本地卷，否则 A4 以后所有步骤全部拿不到结果。不拉外部数据、不造凭证号。
        return buildFromLocalArchive(tenantId, voucherNo.trim());
    }

    /**
     * 批量穿透（审计勾选一批凭证批量取证时用）。
     *
     * @param voucherIds 凭证 ID 集合
     * @return 穿透结果列表
     */
    @Transactional(readOnly = true)
    public List<VoucherTraceVO> traceBatch(List<Long> voucherIds) {
        Long tenantId = TenantContext.getTenantId();
        List<VoucherTraceVO> out = new ArrayList<>();
        if (voucherIds == null) {
            return out;
        }
        for (Long id : voucherIds) {
            if (id != null && id < 0) {
                OpArchive local = archiveMapper.selectById(-id);
                if (local != null) {
                    String bizNo = local.getRefNo() != null && !local.getRefNo().isBlank()
                            ? local.getRefNo() : local.getArchiveNo();
                    out.add(assembleLocalArchive(tenantId, local, bizNo));
                }
                continue;
            }
            VoucherBrief brief = accounting.findVoucherById(tenantId, id);
            if (brief != null) {
                out.add(build(tenantId, brief));
            }
        }
        return out;
    }

    /**
     * 按档案号调阅（外部系统只有档案号时的入口）。
     *
     * <p>返回卷级信息 + 卷内件清单（含件级档号、凭证号）+ 电子附件，
     * 与凭证号入口互补：凭证号入口"从凭证找档案"，本入口"拿到档案号回看卷内内容"。
     *
     * @param archiveNo 档案号
     * @return 调阅结果；查不到返回 null
     */
    @Transactional(readOnly = true)
    public ArchiveTraceVO traceByArchiveNo(String archiveNo) {
        if (archiveNo == null || archiveNo.isBlank()) {
            return null;
        }
        Long tenantId = TenantContext.getTenantId();
        OpArchive archive = com.fssc.archive.framework.db.ArchiveDatabaseDialect.selectFirst(archiveMapper,
                new LambdaQueryWrapper<OpArchive>()
                        .eq(OpArchive::getArchiveNo, archiveNo.trim())
                        .orderByDesc(OpArchive::getId));
        if (archive == null) {
            return null;
        }
        // 密级读侧过滤：按档案号穿透也须校验用户密级。
        securityLevelService.assertReadable(archive);
        ArchiveTraceVO vo = new ArchiveTraceVO();
        vo.setArchive(toArchiveInfo(tenantId, archive));
        vo.setTitle(archive.getTitle());

        List<OpArchiveItem> items = archiveItemMapper.selectList(new LambdaQueryWrapper<OpArchiveItem>()
                .eq(OpArchiveItem::getArchiveId, archive.getId())
                .orderByAsc(OpArchiveItem::getSeqNo));
        Map<Long, SysFile> fileMetadata = archivedFileMetadata(tenantId, items);
        List<ArchiveTraceVO.ItemVO> itemVOs = new ArrayList<>();
        List<String> voucherNos = new ArrayList<>();
        for (OpArchiveItem it : items) {
            ArchiveTraceVO.ItemVO iv = new ArchiveTraceVO.ItemVO();
            iv.setItemId(it.getId());
            iv.setSeqNo(it.getSeqNo());
            iv.setTitle(it.getTitle());
            iv.setVoucherNo(it.getVoucherNo());
            iv.setBillNo(it.getBillNo());
            iv.setItemArchiveNo(it.getArchiveNo());
            iv.setItemDate(it.getItemDate());
            if (it.getVoucherNo() != null && !it.getVoucherNo().isBlank()
                    && !voucherNos.contains(it.getVoucherNo())) {
                voucherNos.add(it.getVoucherNo());
            }
            List<VoucherTraceVO.AttachmentVO> atts = new ArrayList<>();
            for (FileRef ref : parseRefs(it.getFileIds())) {
                Long fid = ref.id();
                SysFile file = ref.local() ? null : fileMetadata.get(fid);
                String fileName = ref.local()
                        ? (localFileService == null ? null : localFileService.localFileName(fid))
                        : (file == null ? null : file.getFileName());
                if (fileName == null && localFileService != null) {
                    fileName = localFileService.localFileName(fid);
                }
                SourceAttachment a = new SourceAttachment(fid, fileName, fileType(fileName), null,
                        file == null ? null : file.getFileSize(),
                        file == null ? it.getContentHash() : file.getFileMd5(), null, null);
                VoucherTraceVO.AttachmentVO av = toAttachment(tenantId, a, true, ref.local());
                if (av.getFileName() == null || av.getFileName().isBlank()) {
                    av.setFileName("未命名附件");
                }
                atts.add(av);
            }
            iv.setAttachments(atts);
            itemVOs.add(iv);
        }
        vo.setItems(itemVOs);
        vo.setItemCount(itemVOs.size());
        vo.setVoucherNos(voucherNos);
        return vo;
    }

    /**
     * 会计凭证查不到时的本地卷回退：按业务编号定位本系统已归档卷，
     * 用真实档案与卷内件附件组装四层链路。
     *
     * <p><b>口径</b>：会计凭证层如实留空（本卷没有对应会计凭证，不编造凭证号/日期/金额），
     * 原始凭证层取卷内件附件，电子档案层与实物位置取真实档案数据。
     * 合成一个负数 voucherId（{@code -archiveId}）供取证包 traceBatch 回填，
     * 与本机附件 {@code local:NN → fileId=-NN} 的负值约定一致，不与会计凭证 ID 撞号。
     *
     * @param tenantId  租户 ID
     * @param bizNo     业务编号（卷内件 bill_no / 卷 ref_no / 卷内件 voucher_no）
     * @return 穿透结果；本地无匹配卷时返回 null
     */
    private VoucherTraceVO buildFromLocalArchive(Long tenantId, String bizNo) {
        if (bizNo == null || bizNo.isBlank()) {
            return null;
        }
        String key = bizNo.trim();
        OpArchive archive = findLocalArchiveByBizNo(key);
        return archive == null ? null : assembleLocalArchive(tenantId, archive, key);
    }

    /** 把本地卷组装成穿透 VO（业务编号查询与负 ID 回填两条路径共用）。 */
    private VoucherTraceVO assembleLocalArchive(Long tenantId, OpArchive archive, String bizNo) {
        // 密级读侧过滤：低密级账号即使拿到业务编号，也不得穿透查看高于其密级的档案。
        securityLevelService.assertReadable(archive);
        VoucherTraceVO vo = new VoucherTraceVO();
        // 合成负凭证号：既是"本地卷穿透"的标记，也供 traceBatch 回填，不与会计凭证撞号。
        vo.setVoucherId(-archive.getId());
        vo.setVoucherNo(bizNo);
        // 会计凭证层如实留空：本卷无会计凭证，不编造日期/金额/期间。
        vo.setVoucherDate(null);
        vo.setAmount(null);
        vo.setPeriod(archive.getArchivePeriod());
        vo.setBillId(null);
        vo.setBillNo(archive.getRefNo());
        vo.setCompanyId(null);
        vo.setStandardVouchers(java.util.List.of());

        // 档案层（含盒位/货架/库房排行列层）
        vo.setArchived(Boolean.TRUE);
        vo.setArchive(toArchiveInfo(tenantId, archive));

        // 原始凭证层：本卷卷内件附件（定稿件，真实数据）
        List<OpArchiveItem> items = archiveItemMapper.selectList(
                new LambdaQueryWrapper<OpArchiveItem>()
                        .eq(OpArchiveItem::getArchiveId, archive.getId())
                        .orderByAsc(OpArchiveItem::getSeqNo));
        List<VoucherTraceVO.AttachmentVO> atts = new ArrayList<>();
        Map<Long, SysFile> fileMetadata = archivedFileMetadata(tenantId, items);
        for (OpArchiveItem it : items) {
            for (FileRef ref : parseRefs(it.getFileIds())) {
                Long fid = ref.id();
                SysFile file = ref.local() ? null : fileMetadata.get(fid);
                String fileName = ref.local()
                        ? (localFileService == null ? null : localFileService.localFileName(fid))
                        : (file == null ? null : file.getFileName());
                if (fileName == null && localFileService != null) {
                    fileName = localFileService.localFileName(fid);
                }
                SourceAttachment a = new SourceAttachment(fid, fileName,
                        fileType(fileName), null, file == null ? null : file.getFileSize(),
                        file == null ? it.getContentHash() : file.getFileMd5(), null, null);
                VoucherTraceVO.AttachmentVO av = toAttachment(tenantId, a, true, ref.local());
                if (av.getFileName() == null || av.getFileName().isBlank()) {
                    av.setFileName("未命名附件");
                }
                atts.add(av);
            }
        }
        vo.setAttachments(atts);
        log.info("[凭证穿透] 本地卷回退命中：业务编号={} archiveId={} archiveNo={} 附件数={}",
                bizNo, archive.getId(), archive.getArchiveNo(), atts.size());
        return vo;
    }

    /**
     * 按业务编号定位本系统已归档卷。
     *
     * <p>依次精确匹配：卷级 ref_no → 卷内件 bill_no → 卷内件 voucher_no。
     * 只取已归档（ARCHIVED）卷，与凭证穿透"看已定稿档案"的语义一致。
     * 同号多卷时取最新一条（id 倒序）。
     */
    private OpArchive findLocalArchiveByBizNo(String bizNo) {
        OpArchive byRef = ArchiveDatabaseDialect.selectFirst(archiveMapper,
                new LambdaQueryWrapper<OpArchive>()
                        .eq(OpArchive::getRefNo, bizNo)
                        .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                        .orderByDesc(OpArchive::getId));
        if (byRef != null) {
            return byRef;
        }
        List<OpArchiveItem> itemHits = archiveItemMapper.selectList(new LambdaQueryWrapper<OpArchiveItem>()
                .select(OpArchiveItem::getArchiveId)
                .and(w -> w.eq(OpArchiveItem::getBillNo, bizNo)
                        .or().eq(OpArchiveItem::getVoucherNo, bizNo))
                .isNotNull(OpArchiveItem::getArchiveId)
                .orderByDesc(OpArchiveItem::getId));
        if (itemHits.isEmpty()) {
            return null;
        }
        List<Long> archiveIds = itemHits.stream().map(OpArchiveItem::getArchiveId).distinct().toList();
        return ArchiveDatabaseDialect.selectFirst(archiveMapper,
                new LambdaQueryWrapper<OpArchive>()
                        .in(OpArchive::getId, archiveIds)
                        .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                        .orderByDesc(OpArchive::getId));
    }

    /** 组装穿透结果。 */
    private VoucherTraceVO build(Long tenantId, VoucherBrief brief) {
        VoucherTraceVO vo = new VoucherTraceVO();
        vo.setVoucherId(brief.voucherId());
        vo.setVoucherNo(brief.voucherNo());
        vo.setVoucherDate(brief.voucherDate());
        vo.setPeriod(brief.period());
        vo.setAmount(brief.amount());
        vo.setBillId(brief.billId());
        vo.setCompanyId(brief.companyId());
        if (brief.billId() != null) {
            try {
                var bill = accounting.findBillForArchive(tenantId, brief.billId());
                if (bill != null) vo.setBillNo(bill.billNo());
            } catch (Exception error) {
                log.warn("[凭证穿透] 来源单号读取失败 voucher={}", brief.voucherId(), error);
            }
        }

        // 原始凭证电子附件直接读取，无需扫描。
        List<SourceAttachment> src = accounting.listVoucherAttachments(tenantId, brief.voucherId());
        List<VoucherTraceVO.AttachmentVO> atts = new ArrayList<>();
        for (SourceAttachment a : src) {
            atts.add(toAttachment(tenantId, a, false, false));
        }
        vo.setAttachments(atts);
        vo.setStandardVouchers(standardVoucherService.listByVoucher(brief.voucherNo(), brief.voucherId())
                .stream().map(VoucherTraceService::toStandardVoucher).toList());

        // 关联档案信息，包含货架号。
        OpArchive archive = findArchiveByVoucher(tenantId, brief.voucherId(), brief.voucherNo());
        if (archive != null) {
            // 密级读侧过滤：穿透入口与列表/详情同一把尺。
            securityLevelService.assertReadable(archive);
            vo.setArchived(Boolean.TRUE);
            vo.setArchive(toArchiveInfo(tenantId, archive));
            // 归档卷内件是"已定稿"的原始凭证，优先于源单据附件
            List<OpArchiveItem> items = archiveItemMapper.selectList(
                    new LambdaQueryWrapper<OpArchiveItem>()
                            .eq(OpArchiveItem::getArchiveId, archive.getId())
                            .orderByAsc(OpArchiveItem::getSeqNo));
            List<VoucherTraceVO.AttachmentVO> archivedAtts = new ArrayList<>();
            Map<Long, SysFile> fileMetadata = archivedFileMetadata(tenantId, items);
            for (OpArchiveItem it : items) {
                for (FileRef ref : parseRefs(it.getFileIds())) {
                    Long fid = ref.id();
                    SysFile file = ref.local() ? null : fileMetadata.get(fid);
                    // 本地上传件不在会计系统 sys_file 里，按本地存储回填文件名
                    String fileName = ref.local()
                            ? (localFileService == null ? null : localFileService.localFileName(fid))
                            : (file == null ? null : file.getFileName());
                    if (fileName == null && localFileService != null) {
                        fileName = localFileService.localFileName(fid);
                    }
                    SourceAttachment a = new SourceAttachment(fid, fileName,
                            fileType(fileName), null, file == null ? null : file.getFileSize(),
                            file == null ? it.getContentHash() : file.getFileMd5(), null, null);
                    VoucherTraceVO.AttachmentVO av = toAttachment(tenantId, a, true, ref.local());
                    if (av.getFileName() == null || av.getFileName().isBlank()) {
                        av.setFileName("未命名附件");
                    }
                    archivedAtts.add(av);
                }
            }
            if (!archivedAtts.isEmpty()) {
                // 归档卷内件置前（定稿件优先），源单据附件作为补充保留
                archivedAtts.addAll(atts);
                vo.setAttachments(archivedAtts);
            }
        } else {
            vo.setArchived(Boolean.FALSE);
        }
        return vo;
    }

    private static StandardVoucherTraceVO toStandardVoucher(ArStandardVoucher row) {
        StandardVoucherKind kind = StandardVoucherKind.fromCode(row.getVoucherKind());
        return new StandardVoucherTraceVO(row.getId(), kind.name(), kind.getLabel(),
                row.getVoucherUniqueNo(), row.getVoucherNo(), row.getVoucherId(), row.getIssueDate(),
                row.getAmount(), row.getTaxAmount(), row.getSellerName(), row.getSellerTin(),
                row.getBuyerName(), row.getBuyerTin(), row.getContentHash(), row.getParseStatus(),
                row.getParseMessage(), row.getVerifyStatus(), row.getCreatedAt());
    }

    /**
     * 查凭证对应的已归档档案卷。
     *
     * <p>依次按 {@code voucher_id}、卷表 {@code ref_no} 精确命中；都未命中时，
     * 历史卷的凭证号可能只记在 {@code op_archive_item.voucher_no}，按该列精确回退取档案 ID。
     */
    private OpArchive findArchiveByVoucher(Long tenantId, Long voucherId, String voucherNo) {
        if (voucherId != null) {
            List<OpArchive> hit = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                    .eq(OpArchive::getVoucherId, voucherId)
                    .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                    .orderByDesc(OpArchive::getId));
            if (!hit.isEmpty()) {
                return hit.get(0);
            }
        }
        if (voucherNo == null || voucherNo.isBlank()) {
            return null;
        }
        List<OpArchive> byNo = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .eq(OpArchive::getRefNo, voucherNo)
                .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                .orderByDesc(OpArchive::getId));
        if (!byNo.isEmpty()) {
            return byNo.get(0);
        }
        List<OpArchiveItem> itemHits = archiveItemMapper.selectList(new LambdaQueryWrapper<OpArchiveItem>()
                .select(OpArchiveItem::getArchiveId)
                .eq(OpArchiveItem::getVoucherNo, voucherNo)
                .isNotNull(OpArchiveItem::getArchiveId)
                .orderByDesc(OpArchiveItem::getId));
        if (itemHits.isEmpty()) {
            return null;
        }
        List<Long> archiveIds = itemHits.stream().map(OpArchiveItem::getArchiveId).distinct().toList();
        List<OpArchive> byItem = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                .in(OpArchive::getId, archiveIds)
                .eq(OpArchive::getArchiveStatus, "ARCHIVED")
                .orderByDesc(OpArchive::getId));
        return byItem.isEmpty() ? null : byItem.get(0);
    }

    /** 组装档案信息（含完整实物位置）。 */
    private VoucherTraceVO.ArchiveInfoVO toArchiveInfo(Long tenantId, OpArchive archive) {
        shelfService.fillArchiveLocations(List.of(archive));
        VoucherTraceVO.ArchiveInfoVO info = new VoucherTraceVO.ArchiveInfoVO();
        info.setArchiveId(archive.getId());
        info.setArchiveNo(archive.getArchiveNo());
        info.setArchiveType(archive.getArchiveType());
        info.setArchiveStatus(archive.getArchiveStatus());
        info.setCarrierType(archive.getCarrierType());
        info.setArchivePeriod(archive.getArchivePeriod());
        info.setArchivedAt(archive.getArchivedAt());
        info.setIntegrityStatus(archive.getIntegrityStatus());
        info.setRetentionYears(archive.getRetentionYears());
        info.setBoxId(archive.getBoxId());
        info.setBoxNo(archive.getBoxNo());
        info.setShelfId(archive.getShelfId());
        info.setShelfCode(archive.getShelfCode());
        info.setAreaName(archive.getAreaName());
        info.setRowNo(archive.getRowNo());
        info.setColNo(archive.getColNo());
        info.setLayerNo(archive.getLayerNo());
        info.setPaperLocation(archive.getPaperLocation());
        return info;
    }

    private Map<Long, SysFile> archivedFileMetadata(Long tenantId, List<OpArchiveItem> items) {
        List<Long> fileIds = items.stream().flatMap(item -> parseIds(item.getFileIds()).stream()).toList();
        if (fileIds.isEmpty()) return Map.of();
        try {
            List<SysFile> files = accounting.listFiles(tenantId, fileIds);
            if (files == null) return Map.of();
            Map<Long, SysFile> metadata = new LinkedHashMap<>();
            for (SysFile file : files) {
                if (file.getId() != null) metadata.put(file.getId(), file);
            }
            return metadata;
        } catch (Exception error) {
            log.warn("[凭证穿透] 卷内文件元数据读取失败", error);
            return Map.of();
        }
    }

    private static String fileType(String fileName) {
        if (fileName == null) return null;
        int dot = fileName.lastIndexOf('.');
        return dot < 0 || dot == fileName.length() - 1 ? null
                : fileName.substring(dot + 1).toUpperCase(java.util.Locale.ROOT);
    }

    /** 附件视图转换：带预览地址（本地件与录入侧件分别标注来源）。 */
    private VoucherTraceVO.AttachmentVO toAttachment(Long tenantId, SourceAttachment a, boolean fromArchive,
                                                     boolean localRef) {
        VoucherTraceVO.AttachmentVO av = new VoucherTraceVO.AttachmentVO();
        av.setFileId(a.fileId());
        av.setFileName(a.fileName());
        av.setFileType(a.fileType());
        av.setFileSize(a.fileSize());
        av.setInvoiceNo(a.invoiceNo());
        av.setContentHash(a.contentHash());
        av.setFromArchive(fromArchive);
        if (a.fileId() != null) {
            // 预览统一走档案系统取流端点：本地件直取本地存储，录入侧件由服务端契约层取字节，
            // 不再向前端下发只有会计系统认得的令牌（令牌代理在未接入会计系统的环境必 500）。
            av.setPreviewUrl("/api/tenant/archive/file/content/" + a.fileId()
                    + (localRef ? "?source=local" : "?source=accounting"));
        }
        return av;
    }

    /** 卷内文件引用：区分本系统上传件（local:NN）与录入侧文件（纯数字 ID）。 */
    private record FileRef(Long id, boolean local) {
    }

    /**
     * 逗号串 → 引用列表（保留 local: 前缀语义，非法项跳过）。
     *
     * <p>与 {@link #parseIds} 的区别：这里把 {@code local:} 前缀翻译成来源标记，
     * 避免本地件与录入侧文件 ID 撞号时取错文件名与取流通道。
     */
    private static List<FileRef> parseRefs(String csv) {
        List<FileRef> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        String s = csv.trim();
        if (s.startsWith("[")) {
            s = s.replace("[", "").replace("]", "");
        }
        for (String part : s.split(",")) {
            String t = part.trim().replace("\"", "");
            if (t.isEmpty()) {
                continue;
            }
            boolean local = t.startsWith("local:");
            if (local) {
                t = t.substring("local:".length()).trim();
            }
            try {
                out.add(new FileRef(Long.valueOf(t), local));
            } catch (NumberFormatException ignored) {
                // 非法项跳过（不抛异常阻断整卷读取）
            }
        }
        return out;
    }

    /** 逗号串 → ID 列表（容错：忽略非法项，不静默丢合法项）。 */
    private static List<Long> parseIds(String csv) {
        List<Long> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        String s = csv.trim();
        if (s.startsWith("[")) {
            s = s.replace("[", "").replace("]", "");
        }
        for (String part : s.split(",")) {
            String t = part.trim().replace("\"", "");
            if (t.isEmpty()) {
                continue;
            }
            // 本地上传件引用形如 local:123，剥前缀后按附件 ID 解析，
            // 使其在凭证穿透与取证包里可见（元数据查不到时降级为"未命名附件"）。
            if (t.startsWith("local:")) {
                t = t.substring("local:".length()).trim();
            }
            try {
                out.add(Long.valueOf(t));
            } catch (NumberFormatException ignored) {
                // 非法项跳过（不抛异常阻断整卷读取）
            }
        }
        return out;
    }
}
