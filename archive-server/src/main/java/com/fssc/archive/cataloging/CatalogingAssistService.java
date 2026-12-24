package com.fssc.archive.cataloging;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import com.fssc.archive.inbound.entity.ArEInvoice;
import com.fssc.archive.inbound.service.EInvoiceXmlParser;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 智能著录辅助：从数电票 XML、文本或 PDF 文本层抽取发票要素。
 *
 * <p>本服务无状态、不写任何业务表，返回的每个字段都标记为 {@code PENDING}；
 * 是否采用、是否保存由人工在元数据表单中确认。图片没有内置 OCR 能力，明确返回不支持。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogingAssistService {

    public static final String STATUS_PENDING = "PENDING";
    private static final int MAX_TEXT_LENGTH = 200_000;
    private static final int PDF_MAX_PAGES = 5;

    private static final Pattern INVOICE_NO = Pattern.compile(
            "(?:发票号码|发票号|数电票号码|电子发票号码)\\s*[:：]?\\s*([0-9A-Za-z]{8,20})");
    private static final Pattern AMOUNT_INCL = Pattern.compile(
            "(?:价税合计|合计金额|金额合计|小写)[^0-9]{0,60}?([0-9][0-9,]*\\.[0-9]{1,2})");
    private static final Pattern AMOUNT_PLAIN = Pattern.compile(
            "(?:金额|合计)\\s*[:：]?\\s*[¥￥]?\\s*([0-9][0-9,]*\\.[0-9]{1,2})");
    private static final Pattern TAX_NO = Pattern.compile(
            "(?:纳税人识别号|统一社会信用代码|税号)\\s*[:：]?\\s*([0-9A-Z]{15,20})");
    private static final Pattern INVOICE_DATE = Pattern.compile(
            "(?:开票日期|凭证日期|填开日期)\\s*[:：]?\\s*(20\\d{2})[-年/](\\d{1,2})[-月/](\\d{1,2})");
    private static final Pattern COUNTERPARTY = Pattern.compile(
            "(?:销售方名称|销方名称|对方单位|往来单位)\\s*[:：]?\\s*([^\\s，,；;]{2,60})");

    private final EInvoiceXmlParser xmlParser;

    public CatalogingSuggestion suggest(String fileName, String text, byte[] content) {
        String name = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);
        if (isImage(name)) {
            return new CatalogingSuggestion("UNSUPPORTED",
                    "图片识别需接入 OCR 服务，请人工录入或改用 XML/文本", List.of());
        }
        String body = text;
        if (body == null || body.isBlank()) {
            if (content == null || content.length == 0) {
                return new CatalogingSuggestion("EMPTY", "未提供可识别的文本或文件内容", List.of());
            }
            if (name.endsWith(".pdf")) {
                return fromPdf(content);
            }
            body = new String(content, StandardCharsets.UTF_8);
        }
        body = truncate(body).replace("\uFEFF", "");
        if (body.isBlank()) {
            return new CatalogingSuggestion("EMPTY", "未提供可识别的文本", List.of());
        }
        if (name.endsWith(".xml") || body.stripLeading().startsWith("<")) {
            return fromXml(body);
        }
        return fromText(body);
    }

    private CatalogingSuggestion fromPdf(byte[] content) {
        String body;
        try (PDDocument document = Loader.loadPDF(content)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(Math.min(PDF_MAX_PAGES, document.getNumberOfPages()));
            body = stripper.getText(document);
        } catch (IOException | RuntimeException error) {
            log.warn("[智能著录] PDF 文本层读取失败: {}", error.getMessage());
            return new CatalogingSuggestion("PDF_TEXT", "PDF 无法读取文本层，请人工录入", List.of());
        }
        if (body == null || body.isBlank()) {
            return new CatalogingSuggestion("PDF_TEXT", "PDF 无文本层（可能为扫描件），需 OCR 或人工录入", List.of());
        }
        CatalogingSuggestion extracted = fromText(truncate(body));
        return new CatalogingSuggestion("PDF_TEXT", extracted.message(), extracted.fields());
    }

    private CatalogingSuggestion fromXml(String xml) {
        ArEInvoice invoice = xmlParser.parse(xml, null);
        Map<String, CatalogingSuggestion.FieldSuggestion> fields = new LinkedHashMap<>();
        add(fields, "invoiceNo", "发票号码", invoice.getInvoiceNo(), 0.98);
        add(fields, "voucherDate", "凭证日期", formatDate(invoice.getInvoiceDate()), 0.95);
        add(fields, "amount", "金额", formatAmount(firstAmount(invoice)), 0.98);
        String taxNo = blankToNull(invoice.getSellerTaxNo()) != null
                ? invoice.getSellerTaxNo() : invoice.getBuyerTaxNo();
        add(fields, "taxNo", "税号", taxNo, 0.95);
        add(fields, "counterparty", "对方单位", invoice.getSellerName(), 0.95);
        if (fields.isEmpty()) {
            String message = invoice.getParseMessage() == null || invoice.getParseMessage().isBlank()
                    ? "XML 未识别出发票要素，请人工录入" : invoice.getParseMessage();
            return new CatalogingSuggestion("RULE_XML", message, List.of());
        }
        return new CatalogingSuggestion("RULE_XML", "XML 识别出 " + fields.size() + " 项，均需人工确认", List.copyOf(fields.values()));
    }

    private CatalogingSuggestion fromText(String text) {
        Map<String, CatalogingSuggestion.FieldSuggestion> fields = new LinkedHashMap<>();
        add(fields, "invoiceNo", "发票号码", firstGroup(INVOICE_NO, text), 0.9);
        add(fields, "voucherDate", "凭证日期", firstDate(text), 0.85);
        add(fields, "amount", "金额", firstGroup(AMOUNT_INCL, text) != null
                ? firstGroup(AMOUNT_INCL, text) : firstGroup(AMOUNT_PLAIN, text), 0.85);
        add(fields, "taxNo", "税号", firstGroup(TAX_NO, text), 0.85);
        add(fields, "counterparty", "对方单位", firstGroup(COUNTERPARTY, text), 0.6);
        if (fields.isEmpty()) {
            return new CatalogingSuggestion("RULE_TEXT", "未识别到发票号、金额或税号，请人工录入", List.of());
        }
        return new CatalogingSuggestion("RULE_TEXT", "文本识别出 " + fields.size() + " 项，均需人工确认", List.copyOf(fields.values()));
    }

    private static void add(Map<String, CatalogingSuggestion.FieldSuggestion> fields,
                            String code, String label, String value, double confidence) {
        String cleaned = blankToNull(value);
        if (cleaned != null) {
            fields.put(code, new CatalogingSuggestion.FieldSuggestion(
                    code, label, cleaned, confidence, STATUS_PENDING));
        }
    }

    private static BigDecimal firstAmount(ArEInvoice invoice) {
        if (invoice.getAmountInclTax() != null) return invoice.getAmountInclTax();
        if (invoice.getAmountExclTax() != null) return invoice.getAmountExclTax();
        return invoice.getTotalAmount();
    }

    private static String formatAmount(BigDecimal amount) {
        return amount == null ? null : amount.stripTrailingZeros().toPlainString();
    }

    private static String formatDate(LocalDate date) {
        return date == null ? null : date.format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) return null;
        return matcher.group(1).replace(",", "").trim();
    }

    private static String firstDate(String text) {
        Matcher matcher = INVOICE_DATE.matcher(text);
        if (!matcher.find()) return null;
        try {
            int month = Integer.parseInt(matcher.group(2));
            int day = Integer.parseInt(matcher.group(3));
            return LocalDate.of(Integer.parseInt(matcher.group(1)), month, day).toString();
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static String truncate(String text) {
        return text.length() <= MAX_TEXT_LENGTH ? text : text.substring(0, MAX_TEXT_LENGTH);
    }

    private static boolean isImage(String name) {
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")
                || name.endsWith(".bmp") || name.endsWith(".tif") || name.endsWith(".tiff")
                || name.endsWith(".gif") || name.endsWith(".webp") || name.endsWith(".ofd");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
