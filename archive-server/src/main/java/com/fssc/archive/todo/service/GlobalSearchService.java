package com.fssc.archive.todo.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.document.entity.ArArchiveSearch;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.ArArchiveSearchMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.entity.ArStandardVoucher;
import com.fssc.archive.inbound.mapper.ArEInvoiceMapper;
import com.fssc.archive.inbound.mapper.ArStandardVoucherMapper;
import com.fssc.archive.security.service.ArchiveSecurityLevelService;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GlobalSearchService {

    private final ArStandardVoucherMapper voucherMapper;
    private final ArEInvoiceMapper invoiceMapper;
    private final OpArchiveMapper archiveMapper;
    private final ArArchiveSearchMapper searchMapper;
    private final ArchiveSecurityLevelService securityLevelService;

    public Map<String, Object> search(String keyword, int limit) {
        String value = keyword == null ? "" : keyword.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("请输入搜索关键词");
        if (value.length() > 100) value = value.substring(0, 100);
        final String kw = value;   // effectively final，供 lambda 引用
        int size = Math.max(1, Math.min(limit, 20));
        String like = "%" + value + "%";
        List<Map<String, Object>> groups = new ArrayList<>();

        List<ArStandardVoucher> vouchers = ArchiveDatabaseDialect.selectTop(voucherMapper,
                new LambdaQueryWrapper<ArStandardVoucher>()
                        .and(query -> query.like(ArStandardVoucher::getVoucherNo, like)
                                .or().like(ArStandardVoucher::getAccountingVoucherNo, like)
                                .or().like(ArStandardVoucher::getVoucherUniqueNo, like))
                        .orderByDesc(ArStandardVoucher::getCreatedAt), size);
        List<Map<String, Object>> voucherItems = vouchers.stream().map(row -> {
            String no = first(row.getVoucherNo(), row.getAccountingVoucherNo(), row.getVoucherUniqueNo());
            return item(row.getId(), no, subtitle(row.getVoucherKind(), row.getIssueDate(), row.getAmount()),
                    "/voucher/trace?voucherNo=" + encode(no));
        }).toList();
        groups.add(group("VOUCHER", "会计凭证", voucherItems));

        List<ArEInvoice> invoices = ArchiveDatabaseDialect.selectTop(invoiceMapper,
                new LambdaQueryWrapper<ArEInvoice>()
                        .and(query -> query.like(ArEInvoice::getInvoiceNo, like)
                                .or().like(ArEInvoice::getInvoiceCode, like)
                                .or().like(ArEInvoice::getVoucherNo, like)
                                .or().like(ArEInvoice::getSellerName, like)
                                .or().like(ArEInvoice::getBuyerName, like))
                        .orderByDesc(ArEInvoice::getCreatedAt), size);
        List<Map<String, Object>> invoiceItems = invoices.stream().map(row -> {
            String no = first(row.getInvoiceNo(), row.getInvoiceCode(), row.getVoucherNo());
            String voucherNo = row.getVoucherNo();
            String route = voucherNo == null || voucherNo.isBlank()
                    ? "/archive/library?keyword=" + encode(no)
                    : "/voucher/trace?voucherNo=" + encode(voucherNo);
            return item(row.getId(), no, subtitle(row.getInvoiceType(), row.getInvoiceDate(), row.getSellerName()),
                    route);
        }).toList();
        groups.add(group("INVOICE", "发票", invoiceItems));

        // 100 万卷压测实证（V2.9.3）：原实现对 op_archive 4 列做 LIKE '%x%' 的 OR，
        // 因 title/ref_no 无索引拖累整个 OR 走全表扫描，全局搜索单次 7~15 秒。
        // 优化：ar_archive_search.search_text 冗余了档号/编码/题名/关联单号/件目录，
        // 统一用它的前缀索引 idx_search_text_prefix 命中 archive_id 再回表，实测 16~20ms。
        // 前缀 0 命中时才回退一次全文表全匹配（低频，保住“中间片段也能搜到”的语义）。
        int probe = Math.max(size * 3, 60);   // 多取一些以覆盖同卷多个命中行(ARCHIVE/ITEM)
        List<ArArchiveSearch> fullTextHits = ArchiveDatabaseDialect.selectTop(searchMapper,
                new LambdaQueryWrapper<ArArchiveSearch>()
                        .likeRight(ArArchiveSearch::getSearchText, kw)
                        .orderByDesc(ArArchiveSearch::getCreatedAt), probe);
        if (fullTextHits.isEmpty()) {
            fullTextHits = ArchiveDatabaseDialect.selectTop(searchMapper,
                    new LambdaQueryWrapper<ArArchiveSearch>()
                            .like(ArArchiveSearch::getSearchText, like)
                            .orderByDesc(ArArchiveSearch::getCreatedAt), probe);
        }
        Map<Long, String> sourceTypes = new LinkedHashMap<>();
        List<Long> hitArchiveIds = new ArrayList<>();
        for (ArArchiveSearch hit : fullTextHits) {
            if (hit.getArchiveId() == null) continue;
            sourceTypes.putIfAbsent(hit.getArchiveId(), hit.getSourceType());
            if (!hitArchiveIds.contains(hit.getArchiveId())) hitArchiveIds.add(hit.getArchiveId());
            if (hitArchiveIds.size() >= size) break;
        }
        List<OpArchive> archives = new ArrayList<>();
        if (!hitArchiveIds.isEmpty()) {
            List<OpArchive> candidates = archiveMapper.selectBatchIds(hitArchiveIds);
            candidates.stream()
                    .filter(securityLevelService::readable)
                    .sorted(Comparator.comparing(OpArchive::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder())))
                    .limit(size)
                    .forEach(archives::add);
        }
        List<Map<String, Object>> archiveItems = archives.stream().map(row -> {
            String source = sourceTypes.get(row.getId());
            return item(row.getId(), first(row.getTitle(), row.getArchiveNo()),
                    subtitle(row.getArchiveNo(), row.getArchiveType(), source == null ? null : "全文命中 " + source),
                    archiveRoute(row));
        }).toList();
        groups.add(group("ARCHIVE", "档案与全文", archiveItems));

        int total = groups.stream().mapToInt(group -> ((List<?>) group.get("items")).size()).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("keyword", value);
        result.put("total", total);
        result.put("groups", groups);
        return result;
    }

    private String archiveRoute(OpArchive row) {
        String status = row.getArchiveStatus();
        if ("PENDING".equals(status) || "ARCHIVING".equals(status)) {
            return "/archive/filing?archiveId=" + row.getId();
        }
        if ("ARCHIVED".equals(status)) {
            return "/archive/library?archiveId=" + row.getId();
        }
        return "/lifecycle?archiveId=" + row.getId();
    }

    private Map<String, Object> group(String type, String label, List<Map<String, Object>> items) {
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("type", type);
        group.put("label", label);
        group.put("items", items);
        return group;
    }

    private Map<String, Object> item(Long id, String title, String subtitle, String route) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("title", title);
        item.put("subtitle", subtitle);
        item.put("route", route);
        return item;
    }

    private String subtitle(Object... values) {
        List<String> parts = new ArrayList<>();
        for (Object value : values) {
            if (value != null && !String.valueOf(value).isBlank()) parts.add(String.valueOf(value));
        }
        return String.join(" · ", parts);
    }

    private String first(Object... values) {
        for (Object value : values) {
            if (value != null && !String.valueOf(value).isBlank()) return String.valueOf(value);
        }
        return "—";
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
