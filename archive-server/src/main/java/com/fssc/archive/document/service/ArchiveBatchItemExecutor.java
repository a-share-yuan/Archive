package com.fssc.archive.document.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.lifecycle.service.ArchiveFascicleService;
import com.fssc.archive.lifecycle.service.ArchiveHandoverService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ArchiveBatchItemExecutor {

    private final ArchiveService archiveService;
    private final ArchiveFascicleService fascicleService;
    private final ArchiveHandoverService handoverService;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    @FsscDataSource("document")
    public void archive(Long archiveId) {
        archiveService.getById(archiveId);
        archiveService.archive(archiveId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    @FsscDataSource("document")
    public OpArchive export(Long archiveId) {
        return archiveService.getById(archiveId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    @FsscDataSource("master")
    public String print(Long archiveId, String printType, int copies) {
        archiveService.getById(archiveId);
        return fascicleService.print(archiveId, null, printType, copies);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    @FsscDataSource("master")
    public Long move(Long archiveId, String fromParty, String toParty, Long newBoxId, String remark) {
        archiveService.getById(archiveId);
        return handoverService.transfer(archiveId, fromParty, toParty, newBoxId, remark);
    }
}
