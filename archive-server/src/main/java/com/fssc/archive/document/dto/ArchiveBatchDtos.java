package com.fssc.archive.document.dto;

import java.util.List;

import com.fssc.archive.document.entity.OpArchive;

public final class ArchiveBatchDtos {

    private ArchiveBatchDtos() {
    }

    public record IdBatchRequest(List<Long> archiveIds) {
    }

    public record PrintBatchRequest(List<Long> archiveIds, String printType, Integer copies) {
    }

    public record MoveBatchRequest(List<Long> archiveIds, String fromParty, String toParty,
                                   Long newBoxId, String remark) {
    }

    public record BatchItemResult<T>(Long id, boolean success, Integer errorCode,
                                     String message, T data) {

        public static <T> BatchItemResult<T> success(Long id, T data) {
            return new BatchItemResult<>(id, true, null, "处理成功", data);
        }

        public static <T> BatchItemResult<T> failure(Long id, int errorCode, String message) {
            return new BatchItemResult<>(id, false, errorCode, message, null);
        }
    }

    public record BatchResult<T>(int total, int success, int failed, List<BatchItemResult<T>> items) {

        public static <T> BatchResult<T> of(List<BatchItemResult<T>> items) {
            int success = (int) items.stream().filter(BatchItemResult::success).count();
            return new BatchResult<>(items.size(), success, items.size() - success, List.copyOf(items));
        }
    }

    public record ArchiveExportItem(Long id, String archiveNo, String title, String refNo,
                                    String archiveType, Integer archiveYear, String archivePeriod,
                                    Integer retentionYears, String archiveStatus,
                                    String integrityStatus, String carrierType,
                                    String filingTime, OpArchive archive) {
    }
}
