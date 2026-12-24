package com.fssc.archive.inbound.service.standard;

import java.io.StringReader;
import java.math.BigDecimal;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public abstract class AbstractXbrlVoucherParser implements StandardVoucherParser {

    private static final String XBRL_NAMESPACE = "http://www.xbrl.org/2003/instance";

    @Override
    public final StandardVoucherDTO parse(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new IllegalArgumentException("电子凭证内容不能为空");
        }
        try {
            Document document = documentBuilder().parse(new InputSource(new StringReader(xml)));
            Element root = document.getDocumentElement();
            if (!"xbrl".equals(root.getLocalName()) || !XBRL_NAMESPACE.equals(root.getNamespaceURI())) {
                throw new IllegalArgumentException("电子凭证根元素必须是 XBRL instance");
            }
            return parseDocument(document);
        } catch (IllegalArgumentException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalArgumentException("电子凭证 XML 解析失败：" + error.getMessage(), error);
        }
    }

    protected abstract StandardVoucherDTO parseDocument(Document document);

    protected static String text(Document document, String... names) {
        NodeList nodes = document.getElementsByTagName("*");
        for (String name : names) {
            for (int i = 0; i < nodes.getLength(); i++) {
                Element element = (Element) nodes.item(i);
                if (name.equals(element.getLocalName()) && !element.getTextContent().isBlank()) {
                    return element.getTextContent().trim();
                }
            }
        }
        return null;
    }

    protected static String currency(Document document) {
        NodeList nodes = document.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if ("measure".equals(element.getLocalName())) {
                String value = element.getTextContent().trim();
                return value.substring(value.indexOf(':') + 1);
            }
        }
        return null;
    }

    protected static BigDecimal decimal(Document document, String... names) {
        String value = text(document, names);
        return value == null ? null : new BigDecimal(value.replace(",", ""));
    }

    protected static String required(Document document, String... names) {
        String value = text(document, names);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("电子凭证缺少必填要素：" + names[0]);
        }
        return value;
    }

    protected static StandardVoucherDTO.StandardVoucherDTOBuilder builder() {
        return StandardVoucherDTO.builder();
    }

    private static DocumentBuilder documentBuilder() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory.newDocumentBuilder();
    }
}
