package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.ArArchiveSearch;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.ArArchiveSearchMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.evidence.entity.ArEvidencePackage;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;
import com.fssc.archive.rule.entity.ArArchiveMetadata;
import com.fssc.archive.rule.mapper.ArArchiveMetadataMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveSearchIndexService {

    /** 卷级目录要素（档案号／编码／关联单号／题名／关联ID／单据号），供「目录检索」不依赖件行即可命中 */
    public static final String ARCHIVE = "ARCHIVE";
    /** 卷级元数据著录值，供自定义著录字段参与检索 */
    public static final String METADATA = "METADATA";
    public static final String ITEM = "ITEM";
    public static final String ATTACHMENT = "ATTACHMENT";
    public static final String REMOTE_FILE = "REMOTE_FILE";
    public static final String EVIDENCE = "EVIDENCE";

    private static final int MAX_TEXT_LENGTH = 60_000;

    private final ArArchiveSearchMapper searchMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper itemMapper;
    private final ArchiveAttachmentMapper attachmentMapper;
    private final ArArchiveMetadataMapper metadataMapper;
    private final AccountingSystemPort accounting;

    /** 索引卷级目录要素。卷号／编码／关联单号／题名任一被检索时应直接命中，不必依赖件行。 */
    public void indexArchive(OpArchive archive) {
        if (archive == null || archive.getId() == null) {
            return;
        }
        delete(archive.getId(), ARCHIVE, archive.getId());
        insert(archive.getId(), ARCHIVE, archive.getId(), text(archive.getArchiveNo(),
                archive.getArchiveCode(), archive.getRefNo(), archive.getTitle(),
                archive.getRelatedIds()));
    }

    /** 索引卷级元数据著录值。一个卷一条 METADATA 行，值为该卷全部著录字段文本。 */
    public void indexMetadata(Long archiveId) {
        if (archiveId == null) {
            return;
        }
        delete(archiveId, METADATA, archiveId);
        List<ArArchiveMetadata> rows = metadataMapper.selectList(new LambdaQueryWrapper<ArArchiveMetadata>()
                .eq(ArArchiveMetadata::getArchiveId, archiveId));
        String joined = rows.stream()
                .map(ArArchiveMetadata::getFieldValue)
                .filter(value -> value != null && !value.isBlank())
                .collect(Collectors.joining(" "));
        insert(archiveId, METADATA, archiveId, text(joined));
    }

    public void indexItem(OpArchiveItem item) {
        if (item == null || item.getId() == null || item.getArchiveId() == null) {
            return;
        }
        delete(item.getArchiveId(), ITEM, item.getId());
        insert(item.getArchiveId(), ITEM, item.getId(), text(item.getTitle(), item.getVoucherNo(),
                item.getBillNo(), item.getArchiveNo(), item.getRemark()));
        indexRemoteFiles(item);
    }

    public void indexItems(List<OpArchiveItem> items) {
        for (OpArchiveItem item : items) {
            indexItem(item);
        }
    }

    public void indexAttachment(ArchiveAttachment attachment) {
        if (attachment == null || attachment.getId() == null || attachment.getArchiveId() == null) {
            return;
        }
        delete(attachment.getArchiveId(), ATTACHMENT, attachment.getId());
        insert(attachment.getArchiveId(), ATTACHMENT, attachment.getId(), text(attachment.getFileName()));
    }

    public void removeAttachment(ArchiveAttachment attachment) {
        if (attachment != null && attachment.getArchiveId() != null && attachment.getId() != null) {
            delete(attachment.getArchiveId(), ATTACHMENT, attachment.getId());
        }
    }

    public void reindexArchive(Long archiveId) {
        if (archiveId == null) {
            return;
        }
        searchMapper.delete(new LambdaQueryWrapper<ArArchiveSearch>()
                .eq(ArArchiveSearch::getArchiveId, archiveId)
                .in(ArArchiveSearch::getSourceType, ARCHIVE, METADATA, ITEM, ATTACHMENT, REMOTE_FILE));
        indexArchive(archiveMapper.selectById(archiveId));
        indexMetadata(archiveId);
        List<OpArchiveItem> items = itemMapper.selectList(new LambdaQueryWrapper<OpArchiveItem>()
                .eq(OpArchiveItem::getArchiveId, archiveId));
        indexItems(items);
        List<ArchiveAttachment> attachments = attachmentMapper.selectList(new LambdaQueryWrapper<ArchiveAttachment>()
                .eq(ArchiveAttachment::getArchiveId, archiveId));
        for (ArchiveAttachment attachment : attachments) {
            indexAttachment(attachment);
        }
    }

    public void indexEvidence(ArEvidencePackage pkg, Set<Long> archiveIds, String catalog, String manifest) {
        if (pkg == null || pkg.getId() == null || archiveIds == null || archiveIds.isEmpty()) {
            return;
        }
        String searchText = text(pkg.getPackageName(), catalog, manifest);
        for (Long archiveId : archiveIds) {
            if (archiveId == null) {
                continue;
            }
            delete(archiveId, EVIDENCE, pkg.getId());
            insert(archiveId, EVIDENCE, pkg.getId(), searchText);
        }
    }

    private void indexRemoteFiles(OpArchiveItem item) {
        List<Long> fileIds = ArchiveIntegrityService.parseIdList(item.getFileIds());
        if (fileIds.isEmpty()) {
            return;
        }
        try {
            Map<Long, String> names = new LinkedHashMap<>();
            for (SysFile file : accounting.listFiles(TenantContext.getTenantId(), fileIds)) {
                if (file != null && file.getId() != null && file.getFileName() != null) {
                    names.put(file.getId(), file.getFileName());
                }
            }
            for (Long fileId : names.keySet()) {
                delete(item.getArchiveId(), REMOTE_FILE, fileId);
                insert(item.getArchiveId(), REMOTE_FILE, fileId, text(names.get(fileId)));
            }
        } catch (Exception ex) {
            log.warn("档案 {} 的远程文件名索引失败（不影响归档）: {}", item.getArchiveId(), ex.getMessage());
        }
    }

    private void delete(Long archiveId, String sourceType, Long sourceId) {
        searchMapper.delete(new LambdaQueryWrapper<ArArchiveSearch>()
                .eq(ArArchiveSearch::getArchiveId, archiveId)
                .eq(ArArchiveSearch::getSourceType, sourceType)
                .eq(ArArchiveSearch::getSourceId, sourceId));
    }

    private void insert(Long archiveId, String sourceType, Long sourceId, String searchText) {
        if (searchText == null || searchText.isBlank()) {
            return;
        }
        ArArchiveSearch row = new ArArchiveSearch();
        row.setTenantId(TenantContext.getTenantId());
        row.setArchiveId(archiveId);
        row.setSourceType(sourceType);
        row.setSourceId(sourceId);
        row.setSearchText(searchText);
        row.setCreatedAt(LocalDateTime.now());
        searchMapper.insert(row);
    }

    private static String text(String... values) {
        String joined = java.util.Arrays.stream(values)
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(" "));
        return joined.length() <= MAX_TEXT_LENGTH ? joined : joined.substring(0, MAX_TEXT_LENGTH);
    }
}
