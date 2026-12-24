package com.fssc.archive.inbound.service;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.fssc.archive.inbound.entity.ArEInvoice;

import lombok.extern.slf4j.Slf4j;

/**
 * 数电票 XML 结构化解析器。
 *
 * <p>全电发票 XML 没有唯一固定 schema（税务标准、行业变体并存），本解析器采用
 * <b>标签名候选 + 深度优先全文搜索</b>的容错策略：对常见中英文字段名逐个尝试，
 * 任一命中即取。解析失败不抛异常，返回带 FAILED 状态的实体供留痕。</p>
 *
 * <p><b>安全</b>：禁用外部实体与外部 DTD，防 XXE（XML 来自外部业务系统，不可信）。</p>
 */
@Slf4j
@Component
public class EInvoiceXmlParser {

    /** 发票号码候选标签（数电票 20 位号码）。 */
    private static final List<String> INVOICE_NO = List.of(
            "InvoiceNo", "InvoiceNumber", "InvoiceCode", "Fpbm", "发票号码", "数电票号码", "电子发票号码");
    /** 开票日期候选。 */
    private static final List<String> INVOICE_DATE = List.of(
            "InvoiceDate", "IssueDate", "BillDate", "Kprq", "开票日期", "填开日期");
    /** 不含税金额候选。 */
    private static final List<String> AMOUNT_EXCL = List.of(
            "AmountExclTax", "TotalAmountExclTax", "Amount", "Jshj", "合计金额", "金额", "不含税金额");
    /** 税额候选。 */
    private static final List<String> TAX_AMOUNT = List.of(
            "TaxAmount", "TotalTax", "Tax", "Se", "合计税额", "税额");
    /** 价税合计候选。 */
    private static final List<String> AMOUNT_INCL = List.of(
            "AmountInclTax", "Total", "TotalAmount", "Jshj", "价税合计", "合计金额（含税）");
    /** 销售方名称。 */
    private static final List<String> SELLER_NAME = List.of(
            "SellerName", "Seller", "Xsfmc", "销售方名称", "销方名称");
    /** 销售方税号。 */
    private static final List<String> SELLER_TAX = List.of(
            "SellerTaxNo", "SellerTaxId", "Xsfnsrsbh", "销售方纳税人识别号", "销方税号");
    /** 购买方名称。 */
    private static final List<String> BUYER_NAME = List.of(
            "BuyerName", "Buyer", "Gfmc", "购买方名称", "购方名称");
    /** 购买方税号。 */
    private static final List<String> BUYER_TAX = List.of(
            "BuyerTaxNo", "BuyerTaxId", "Gfnsrsbh", "购买方纳税人识别号", "购方税号");

    /**
     * 解析 XML 为结构化实体。
     *
     * @param xml           XML 文本
     * @param sourceFileId  来源文件 ID（可选）
     * @return 解析结果（parseStatus=PARSED/FAILED）
     */
    public ArEInvoice parse(String xml, String sourceFileId) {
        ArEInvoice row = new ArEInvoice();
        row.setInvoiceFileId(sourceFileId);
        row.setContentHash(sha256(xml));
        row.setRawXml(truncate(xml, 60000));

        if (xml == null || xml.isBlank()) {
            row.setParseStatus("FAILED");
            row.setParseMessage("XML 内容为空");
            return row;
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // XXE 防护：外部系统 XML 不可信
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setNamespaceAware(false); // 容错：忽略命名空间前缀差异

            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            doc.getDocumentElement().normalize();

            row.setInvoiceNo(firstText(doc, INVOICE_NO));
            row.setInvoiceDate(parseDate(firstText(doc, INVOICE_DATE)));
            row.setAmountExclTax(decimal(firstText(doc, AMOUNT_EXCL)));
            row.setTaxAmount(decimal(firstText(doc, TAX_AMOUNT)));
            row.setAmountInclTax(decimal(firstText(doc, AMOUNT_INCL)));
            row.setSellerName(firstText(doc, SELLER_NAME));
            row.setSellerTaxNo(firstText(doc, SELLER_TAX));
            row.setBuyerName(firstText(doc, BUYER_NAME));
            row.setBuyerTaxNo(firstText(doc, BUYER_TAX));
            row.setInvoiceType("DIGITAL_INVOICE");

            if (row.getInvoiceNo() == null || row.getInvoiceNo().isBlank()) {
                row.setParseStatus("FAILED");
                row.setParseMessage("未识别出发票号码（不支持的XML结构）");
            } else {
                row.setParseStatus("PARSED");
                row.setParseMessage("解析成功");
            }
        } catch (Exception ex) {
            row.setParseStatus("FAILED");
            row.setParseMessage("XML 解析失败：" + ex.getMessage());
            log.warn("[数电票] XML 解析失败：{}", ex.getMessage());
        }
        return row;
    }

    /**
     * 深度优先搜索第一个匹配标签的文本值。
     * 先精确匹配标签名，再匹配去命名空间后的本地名。
     */
    private static String firstText(Document doc, List<String> candidates) {
        for (String candidate : candidates) {
            String value = findByLocalName(doc.getDocumentElement(), candidate);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String findByLocalName(Element root, String wanted) {
        NodeList all = root.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Node n = all.item(i);
            if (n.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            String tag = n.getNodeName();
            int colon = tag.indexOf(':');
            String local = colon >= 0 ? tag.substring(colon + 1) : tag;
            if (wanted.equalsIgnoreCase(local) || wanted.equals(tag)) {
                String text = n.getTextContent();
                return text == null ? null : text.trim();
            }
        }
        return null;
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String v = s.trim().substring(0, Math.min(10, s.trim().length()));
        try {
            return LocalDate.parse(v, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static BigDecimal decimal(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(s.trim().replace(",", ""));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String sha256(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(
                    md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return null;
        }
    }

    private static String truncate(String s, int max) {
        return s == null ? null : (s.length() <= max ? s : s.substring(0, max));
    }

    /** 调试用：把 Document 序列化为字符串（当前保留，供后续解析器自检）。 */
    @SuppressWarnings("unused")
    private static String serialize(Document doc) {
        try {
            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer t = tf.newTransformer();
            t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            StringWriter sw = new StringWriter();
            t.transform(new DOMSource(doc), new StreamResult(sw));
            return sw.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
