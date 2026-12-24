package com.fssc.archive.integration.adapter;

import com.fssc.archive.framework.facade.ImageFacade;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.SourceAttachment;
import com.fssc.archive.integration.model.SysFile;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 文件门面适配器 —— 把 {@link ImageFacade} 的调用转到 {@link AccountingSystemPort} 契约。
 */
@Component
@RequiredArgsConstructor
public class ArchiveImageFacadeAdapter implements ImageFacade {

    private final AccountingSystemPort accounting;

    @Override
    public List<Long> getFileIdsByBillId(Long billId) {
        return accounting.listBillAttachments(TenantContext.getTenantId(), billId).stream()
                .map(SourceAttachment::fileId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
    }

    @Override
    public SysFile moveFileToArchive(Long fileId) {
        SourceAttachment moved = accounting.moveFileToArchive(TenantContext.getTenantId(), fileId);
        if (moved == null) {
            return null;
        }
        SysFile f = new SysFile();
        f.setId(moved.fileId());
        f.setFileName(moved.fileName());
        f.setFilePath(moved.fileUrl());
        f.setFileMd5(moved.contentHash());
        f.setFileSize(moved.fileSize());
        f.setZone("ARCHIVE");
        return f;
    }
}
