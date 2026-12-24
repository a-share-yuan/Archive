package com.fssc.archive.cataloging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.fssc.archive.inbound.service.EInvoiceXmlParser;

class CatalogingAssistServiceTest {

    private final CatalogingAssistService service = new CatalogingAssistService(new EInvoiceXmlParser());

    @Test
    void extractsLabeledFieldsFromInvoiceTextAsPending() {
        String text = """
                电子发票（普通发票）
                发票号码：24312000000012345678
                开票日期：2026年11月20日
                购买方名称：某某科技有限公司
                销售方名称：上海测试供应链有限公司
                纳税人识别号：91310000MA1FL0XXXX
                价税合计（大写）壹仟贰佰叁拾肆元伍角陆分 （小写）¥1234.56
                """;

        CatalogingSuggestion suggestion = service.suggest("invoice.txt", text, null);
        Map<String, String> values = values(suggestion);

        assertEquals("RULE_TEXT", suggestion.engine());
        assertEquals("24312000000012345678", values.get("invoiceNo"));
        assertEquals("2026-11-20", values.get("voucherDate"));
        assertEquals("1234.56", values.get("amount"));
        assertEquals("91310000MA1FL0XXXX", values.get("taxNo"));
        assertEquals("上海测试供应链有限公司", values.get("counterparty"));
        assertAllPending(suggestion);
        assertTrue(suggestion.message().contains("人工确认"));
    }

    @Test
    void extractsStructuredInvoiceXmlWithoutAnyPersistence() {
        String xml = """
                <Invoice>
                  <InvoiceNo>24312000000012345678</InvoiceNo>
                  <InvoiceDate>2026-11-20</InvoiceDate>
                  <AmountInclTax>1234.56</AmountInclTax>
                  <SellerTaxNo>91310000MA1FL0XXXX</SellerTaxNo>
                  <SellerName>上海测试供应链有限公司</SellerName>
                </Invoice>
                """;

        CatalogingSuggestion suggestion = service.suggest("invoice.xml", xml, null);
        Map<String, String> values = values(suggestion);

        assertEquals("RULE_XML", suggestion.engine());
        assertEquals("24312000000012345678", values.get("invoiceNo"));
        assertEquals("2026-11-20", values.get("voucherDate"));
        assertEquals("1234.56", values.get("amount"));
        assertEquals("91310000MA1FL0XXXX", values.get("taxNo"));
        assertEquals("上海测试供应链有限公司", values.get("counterparty"));
        assertAllPending(suggestion);
    }

    @Test
    void xmlContentIsDetectedEvenWithoutFileName() {
        String xml = "<root><InvoiceNo>24312000000012345678</InvoiceNo></root>";
        CatalogingSuggestion suggestion = service.suggest(null, xml, null);
        assertEquals("RULE_XML", suggestion.engine());
        assertEquals("24312000000012345678", values(suggestion).get("invoiceNo"));
    }

    @Test
    void imagesAreRejectedWithExplicitOcrBoundary() {
        CatalogingSuggestion suggestion = service.suggest("voucher.png",
                null, new byte[] { (byte) 0x89, 'P', 'N', 'G' });
        assertEquals("UNSUPPORTED", suggestion.engine());
        assertTrue(suggestion.fields().isEmpty());
        assertTrue(suggestion.message().contains("OCR"));
    }

    @Test
    void unmatchedTextReturnsNoSuggestions() {
        CatalogingSuggestion suggestion = service.suggest("note.txt", "今天天气不错，没有票据信息", null);
        assertEquals("RULE_TEXT", suggestion.engine());
        assertTrue(suggestion.fields().isEmpty());
    }

    @Test
    void blankInputReturnsEmptyState() {
        CatalogingSuggestion suggestion = service.suggest("note.txt", "   ", null);
        assertEquals("EMPTY", suggestion.engine());
        assertTrue(suggestion.fields().isEmpty());
    }

    @Test
    void invalidPdfDoesNotThrowAndReturnsExplicitState() {
        CatalogingSuggestion suggestion = service.suggest("scan.pdf", null, "not-a-pdf".getBytes(StandardCharsets.UTF_8));
        assertEquals("PDF_TEXT", suggestion.engine());
        assertTrue(suggestion.fields().isEmpty());
        assertFalse(suggestion.message().isBlank());
    }

    private static Map<String, String> values(CatalogingSuggestion suggestion) {
        return suggestion.fields().stream()
                .collect(Collectors.toMap(CatalogingSuggestion.FieldSuggestion::code,
                        CatalogingSuggestion.FieldSuggestion::value, (a, b) -> a));
    }

    private static void assertAllPending(CatalogingSuggestion suggestion) {
        assertFalse(suggestion.fields().isEmpty());
        for (CatalogingSuggestion.FieldSuggestion field : suggestion.fields()) {
            assertEquals("PENDING", field.status(), field.code());
            assertTrue(field.confidence() > 0 && field.confidence() <= 1.0, field.code());
        }
    }
}
