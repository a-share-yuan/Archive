package com.fssc.archive.todo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.document.entity.ArArchiveSearch;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArArchiveSearchMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.security.service.ArchiveSecurityLevelService;

class GlobalSearchServiceTest {

    private ArStandardVoucherMapper voucherMapper;
    private ArEInvoiceMapper invoiceMapper;
    private OpArchiveMapper archiveMapper;
    private ArArchiveSearchMapper searchMapper;
    private ArchiveSecurityLevelService securityLevelService;
    private GlobalSearchService service;

    @BeforeEach
    void setUp() {
        voucherMapper = mock(ArStandardVoucherMapper.class);
        invoiceMapper = mock(ArEInvoiceMapper.class);
        archiveMapper = mock(OpArchiveMapper.class);
        searchMapper = mock(ArArchiveSearchMapper.class);
        securityLevelService = mock(ArchiveSecurityLevelService.class);
        when(securityLevelService.readable(any())).thenReturn(true);
        service = new GlobalSearchService(voucherMapper, invoiceMapper, archiveMapper, searchMapper,
                securityLevelService);
    }

    @Test
    void groupsResultsWithVoucherFirstAndAddsRoutes() {
        ArStandardVoucher voucher = new ArStandardVoucher();
        voucher.setId(1L);
        voucher.setVoucherNo("V-001");
        voucher.setVoucherKind("DIGITAL_INVOICE");
        voucher.setIssueDate(LocalDate.now());
        voucher.setAmount(new BigDecimal("123.45"));
        voucher.setCreatedAt(LocalDateTime.now());
        when(voucherMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(voucher)));

        ArEInvoice invoice = new ArEInvoice();
        invoice.setId(2L);
        invoice.setInvoiceNo("I-002");
        invoice.setVoucherNo("V-002");
        invoice.setInvoiceType("DIGITAL_INVOICE");
        invoice.setSellerName("卖方");
        invoice.setCreatedAt(LocalDateTime.now());
        when(invoiceMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(invoice)));

        OpArchive archive = archive(3L, "AR-003", "案卷标题");
        ArArchiveSearch hit = searchHit(3L, "001");
        when(searchMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(hit)));
        when(archiveMapper.selectBatchIds(anyCollection())).thenReturn(List.of(archive));

        Map<String, Object> result = service.search("001", 8);

        assertEquals("001", result.get("keyword"));
        assertEquals(3, result.get("total"));
        List<Map<String, Object>> groups = groups(result);
        assertEquals(List.of("VOUCHER", "INVOICE", "ARCHIVE"),
                groups.stream().map(row -> row.get("type")).toList());
        assertEquals("/voucher/trace?voucherNo=V-001", items(groups.get(0)).get(0).get("route"));
        assertEquals("/voucher/trace?voucherNo=V-002", items(groups.get(1)).get(0).get("route"));
        assertEquals("/archive/filing?archiveId=3", items(groups.get(2)).get(0).get("route"));
    }

    @Test
    void fullTextHitAddsArchiveMissingFromDirectQueryWithoutDuplicates() {
        when(voucherMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of()));
        when(invoiceMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of()));
        when(archiveMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of()));
        ArArchiveSearch hit = new ArArchiveSearch();
        hit.setArchiveId(9L);
        hit.setSourceType("INVOICE");
        hit.setSearchText("全文关键词");
        hit.setCreatedAt(LocalDateTime.now());
        when(searchMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(hit)));
        when(archiveMapper.selectBatchIds(anyCollection())).thenReturn(List.of(archive(9L, "AR-009", "全文案卷")));

        List<Map<String, Object>> archives = items(groups(service.search("全文关键词", 8)).get(2));

        assertEquals(1, archives.size());
        assertEquals(9L, archives.get(0).get("id"));
        assertEquals("/archive/filing?archiveId=9", archives.get(0).get("route"));
        assertTrue(((String) archives.get(0).get("subtitle")).contains("全文命中 INVOICE"));
    }

    @Test
    void archivedArchiveRoutesToLibraryDetail() {
        when(voucherMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of()));
        when(invoiceMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of()));
        OpArchive archived = archive(4L, "AR-004", "已归档卷");
        archived.setArchiveStatus("ARCHIVED");
        when(searchMapper.selectPage(any(Page.class), any())).thenAnswer(records(List.of(searchHit(4L, "已归档"))));
        when(archiveMapper.selectBatchIds(anyCollection())).thenReturn(List.of(archived));

        List<Map<String, Object>> archives = items(groups(service.search("已归档", 8)).get(2));

        assertEquals("/archive/library?archiveId=4", archives.get(0).get("route"));
    }

    @Test
    void blankKeywordIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.search("  ", 8));
    }

    private static ArArchiveSearch searchHit(Long archiveId, String keyword) {
        ArArchiveSearch hit = new ArArchiveSearch();
        hit.setArchiveId(archiveId);
        hit.setSourceType("ARCHIVE");
        hit.setSearchText(keyword);
        hit.setCreatedAt(LocalDateTime.now());
        return hit;
    }

    private static OpArchive archive(Long id, String archiveNo, String title) {
        OpArchive row = new OpArchive();
        row.setId(id);
        row.setArchiveNo(archiveNo);
        row.setTitle(title);
        row.setArchiveType("VOUCHER");
        row.setArchiveStatus("PENDING");
        row.setCreateTime(LocalDateTime.now());
        return row;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> groups(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("groups");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> group) {
        return (List<Map<String, Object>>) group.get("items");
    }

    private static <T> Answer<Page<T>> records(List<T> rows) {
        return invocation -> {
            Page<T> page = invocation.getArgument(0);
            page.setRecords(rows);
            return page;
        };
    }
}
