package com.fssc.archive.document.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.dto.ArchiveBatchDtos.ArchiveExportItem;
import com.fssc.archive.document.dto.ArchiveBatchDtos.BatchItemResult;
import com.fssc.archive.document.dto.ArchiveBatchDtos.BatchResult;
import com.fssc.archive.document.dto.ArchiveBatchDtos.IdBatchRequest;
import com.fssc.archive.document.dto.ArchiveBatchDtos.MoveBatchRequest;
import com.fssc.archive.document.dto.ArchiveBatchDtos.PrintBatchRequest;
import com.fssc.archive.document.entity.OpArchive;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveBatchService {

    private static final int MAX_BATCH_SIZE = 100;

    private final ArchiveBatchItemExecutor itemExecutor;

    public BatchResult<Void> archive(IdBatchRequest request) {
        return execute(request == null ? null : request.archiveIds(), id -> {
            itemExecutor.archive(id);
            return null;
        });
    }

    public BatchResult<ArchiveExportItem> export(IdBatchRequest request) {
        return execute(request == null ? null : request.archiveIds(), id -> {
            OpArchive archive = itemExecutor.export(id);
            return new ArchiveExportItem(id, archive.getArchiveNo(), archive.getTitle(),
                    archive.getRefNo(), archive.getArchiveType(), archive.getArchiveYear(),
                    archive.getArchivePeriod(), archive.getRetentionYears(), archive.getArchiveStatus(),
                    archive.getIntegrityStatus(), archive.getCarrierType(),
                    archive.getFilingTime() == null ? null : archive.getFilingTime().toString(), archive);
        });
    }

    public BatchResult<String> print(PrintBatchRequest request) {
        if (request == null || request.printType() == null || request.printType().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择打印类型");
        }
        int copies = request.copies() == null ? 1 : request.copies();
        if (copies < 1 || copies > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "打印份数须在 1~100 之间");
        }
        return execute(request.archiveIds(), id -> itemExecutor.print(id, request.printType(), copies));
    }

    public BatchResult<Long> move(MoveBatchRequest request) {
        if (request == null || request.fromParty() == null || request.fromParty().isBlank()
                || request.toParty() == null || request.toParty().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "交出方和接收方均为必填");
        }
        return execute(request == null ? null : request.archiveIds(), id -> itemExecutor.move(id,
                request.fromParty(), request.toParty(), request.newBoxId(), request.remark()));
    }

    private <T> BatchResult<T> execute(List<Long> archiveIds, ItemAction<T> action) {
        validateIds(archiveIds);
        List<BatchItemResult<T>> items = new java.util.ArrayList<>(archiveIds.size());
        for (Long archiveId : archiveIds) {
            try {
                items.add(BatchItemResult.success(archiveId, action.execute(archiveId)));
            } catch (BizException ex) {
                log.warn("批量档案操作失败: archiveId={}, code={}, message={}",
                        archiveId, ex.getCode(), ex.getMessage());
                items.add(BatchItemResult.failure(archiveId, ex.getCode(), ex.getMessage()));
            } catch (Exception ex) {
                log.error("批量档案操作异常: archiveId={}", archiveId, ex);
                // 不能再把真实原因吞成一句通用话：现场"状态已归档中但批量报500"就是
                // startFlow 调 FSSC 桥失败，被这里抹平后测试人员完全无从判断。
                // 保留原前缀（兼容既有判读），把异常原因附在括号里，最多 160 字。
                String detail = ex.getMessage() == null || ex.getMessage().isBlank()
                        ? ex.getClass().getSimpleName() : ex.getMessage().replaceAll("\\s+", " ");
                if (detail.length() > 160) detail = detail.substring(0, 160) + "…";
                items.add(BatchItemResult.failure(archiveId, ErrorCode.SYSTEM_ERROR.getCode(),
                        "该卷处理失败，请稍后重试或联系管理员（原因：" + detail + "）"));
            }
        }
        return BatchResult.of(items);
    }

    private void validateIds(List<Long> archiveIds) {
        if (archiveIds == null || archiveIds.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请至少选择一卷档案");
        }
        if (archiveIds.size() > MAX_BATCH_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单次最多处理 " + MAX_BATCH_SIZE + " 卷档案");
        }
        Set<Long> seen = new HashSet<>();
        for (Long archiveId : archiveIds) {
            if (archiveId == null || archiveId <= 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案ID须为正整数");
            }
            if (!seen.add(archiveId)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "档案ID不能重复: " + archiveId);
            }
        }
    }

    @FunctionalInterface
    private interface ItemAction<T> {
        T execute(Long archiveId);
    }
}
