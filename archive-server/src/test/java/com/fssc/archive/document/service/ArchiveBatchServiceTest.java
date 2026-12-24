package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.dto.ArchiveBatchDtos.ArchiveExportItem;
import com.fssc.archive.document.dto.ArchiveBatchDtos.BatchItemResult;
import com.fssc.archive.document.dto.ArchiveBatchDtos.BatchResult;
import com.fssc.archive.document.dto.ArchiveBatchDtos.IdBatchRequest;
import com.fssc.archive.document.dto.ArchiveBatchDtos.MoveBatchRequest;
import com.fssc.archive.document.dto.ArchiveBatchDtos.PrintBatchRequest;
import com.fssc.archive.document.entity.OpArchive;

class ArchiveBatchServiceTest {

    private final ArchiveBatchItemExecutor executor = mock(ArchiveBatchItemExecutor.class);
    private final ArchiveBatchService service = new ArchiveBatchService(executor);

    @Test
    void archiveContinuesAfterBusinessAndUnexpectedFailures() {
        doThrow(new BizException(ErrorCode.PARAM_INVALID, "四性检测不通过"))
                .when(executor).archive(2L);
        doThrow(new IllegalStateException("database unavailable"))
                .when(executor).archive(4L);

        BatchResult<Void> result = service.archive(new IdBatchRequest(List.of(1L, 2L, 3L, 4L)));

        assertEquals(4, result.total());
        assertEquals(2, result.success());
        assertEquals(2, result.failed());
        assertEquals(result.total(), result.items().size());
        assertEquals(result.success() + result.failed(), result.total());
        assertTrue(result.items().get(0).success());
        assertFalse(result.items().get(1).success());
        assertEquals(ErrorCode.PARAM_INVALID.getCode(), result.items().get(1).errorCode());
        assertEquals(new BizException(ErrorCode.PARAM_INVALID, "四性检测不通过").getMessage(),
                result.items().get(1).message());
        assertTrue(result.items().get(2).success());
        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), result.items().get(3).errorCode());
        assertTrue(result.items().get(3).message().startsWith("该卷处理失败，请稍后重试或联系管理员（原因："));
        assertTrue(result.items().get(3).message().contains("database unavailable"));
        verify(executor).archive(1L);
        verify(executor).archive(2L);
        verify(executor).archive(3L);
        verify(executor).archive(4L);
    }

    @Test
    void exportReturnsRowsAndFailureDetails() {
        OpArchive first = new OpArchive();
        first.setId(1L);
        first.setArchiveNo("AR-2026-001");
        first.setTitle("2026 凭证");
        when(executor.export(1L)).thenReturn(first);
        when(executor.export(2L)).thenThrow(new BizException(ErrorCode.FORBIDDEN, "无权查看该档案"));

        BatchResult<ArchiveExportItem> result = service.export(new IdBatchRequest(List.of(1L, 2L)));

        assertEquals(2, result.total());
        assertEquals(1, result.success());
        assertEquals(1, result.failed());
        assertEquals("AR-2026-001", result.items().get(0).data().archiveNo());
        assertEquals(first, result.items().get(0).data().archive());
        assertEquals(2L, result.items().get(1).id());
        assertEquals(new BizException(ErrorCode.FORBIDDEN, "无权查看该档案").getMessage(),
                result.items().get(1).message());
    }

    @Test
    void printAndMoveReturnPerItemBusinessIds() {
        when(executor.print(1L, "ARCHIVE_COVER", 2)).thenReturn("PR202600001");
        when(executor.move(3L, "档案室", "财务部", 8L, "年度移交"))
                .thenReturn(99L);

        BatchResult<String> printed = service.print(new PrintBatchRequest(List.of(1L), "ARCHIVE_COVER", 2));
        BatchResult<Long> moved = service.move(new MoveBatchRequest(
                List.of(3L), "档案室", "财务部", 8L, "年度移交"));

        assertEquals("PR202600001", printed.items().get(0).data());
        assertEquals(99L, moved.items().get(0).data());
    }

    @Test
    void invalidBatchRequestsAreRejectedBeforeAnyItemRuns() {
        assertThrows(BizException.class, () -> service.archive(new IdBatchRequest(List.of())));
        assertThrows(BizException.class, () -> service.archive(new IdBatchRequest(List.of(1L, 1L))));
        assertThrows(BizException.class, () -> service.archive(new IdBatchRequest(List.of(0L))));
        assertThrows(BizException.class, () -> service.print(new PrintBatchRequest(List.of(1L), "", 1)));
        assertThrows(BizException.class, () -> service.move(new MoveBatchRequest(
                List.of(1L), "", "财务部", null, null)));
    }

    @Test
    void itemDetailsCanBeFilteredWithoutLosingCounts() {
        doThrow(new BizException(ErrorCode.PARAM_INVALID, "卷内无件"))
                .when(executor).archive(2L);

        BatchResult<Void> result = service.archive(new IdBatchRequest(List.of(1L, 2L, 3L)));
        List<BatchItemResult<Void>> failures = result.items().stream()
                .filter(item -> !item.success()).toList();

        assertEquals(1, failures.size());
        assertEquals(2L, failures.get(0).id());
        assertEquals(result.total(), result.success() + result.failed());
    }
}
