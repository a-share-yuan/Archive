package com.fssc.archive.trust;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

final class InclusiveCanonicalizer {

    private static final String XML_NS = "http://www.w3.org/XML/1998/namespace";
    private static final String XMLNS_NS = "http://www.w3.org/2000/xmlns/";

    private InclusiveCanonicalizer() {
    }

    static byte[] canonicalize(Element root) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        writeNode(root, output, new LinkedHashMap<>());
        return output.toByteArray();
    }

    private static void writeNode(Node node, ByteArrayOutputStream output, Map<String, String> inherited) {
        switch (node.getNodeType()) {
            case Node.ELEMENT_NODE -> writeElement((Element) node, output, inherited);
            case Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> writeText(node.getNodeValue(), output);
            case Node.PROCESSING_INSTRUCTION_NODE -> {
                write(output, "<?");
                write(output, node.getNodeName());
                String data = node.getNodeValue();
                if (data != null && !data.isEmpty()) {
                    write(output, " ");
                    write(output, data);
                }
                write(output, "?>");
            }
            default -> {
            }
        }
    }

    private static void writeElement(Element element, ByteArrayOutputStream output, Map<String, String> inherited) {
        Map<String, String> namespaces = new LinkedHashMap<>(inherited);
        NamedNodeMap attributes = element.getAttributes();
        List<Attr> ordinaryAttributes = new ArrayList<>();
        for (int i = 0; i < attributes.getLength(); i++) {
            Attr attribute = (Attr) attributes.item(i);
            if (XMLNS_NS.equals(attribute.getNamespaceURI())) {
                namespaces.put(attribute.getLocalName(), attribute.getValue());
            } else {
                ordinaryAttributes.add(attribute);
            }
        }
        ordinaryAttributes.sort(Comparator.comparing((Attr attribute) -> attribute.getNamespaceURI() == null
                        ? "" : attribute.getNamespaceURI())
                .thenComparing(Attr::getLocalName));

        write(output, "<");
        writeQualifiedName(element, namespaces, output);
        List<Attr> namespaceAttributes = namespaces.entrySet().stream()
                .filter(entry -> !"xml".equals(entry.getKey()))
                .map(entry -> {
                    Attr attribute = element.getOwnerDocument().createAttributeNS(XMLNS_NS,
                            entry.getKey().isEmpty() ? "xmlns" : "xmlns:" + entry.getKey());
                    attribute.setValue(entry.getValue());
                    return attribute;
                })
                .sorted(Comparator.comparing(Attr::getName))
                .toList();
        for (Attr attribute : namespaceAttributes) {
            writeAttribute(attribute, output);
        }
        for (Attr attribute : ordinaryAttributes) {
            if (!XML_NS.equals(attribute.getNamespaceURI()) && !XMLNS_NS.equals(attribute.getNamespaceURI())) {
                writeAttribute(attribute, output);
            }
        }
        write(output, ">");
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            writeNode(child, output, namespaces);
        }
        write(output, "</");
        writeQualifiedName(element, namespaces, output);
        write(output, ">");
    }

    private static void writeQualifiedName(Element element, Map<String, String> namespaces,
                                           ByteArrayOutputStream output) {
        String prefix = element.getPrefix();
        String localName = element.getLocalName() == null ? element.getNodeName() : element.getLocalName();
        if (prefix != null && !prefix.isEmpty()) {
            write(output, prefix + ":" + localName);
        } else if (localName.contains(":")) {
            write(output, localName);
        } else {
            write(output, localName);
        }
    }

    private static void writeAttribute(Attr attribute, ByteArrayOutputStream output) {
        write(output, " " + attribute.getName() + "=\"");
        writeAttributeValue(attribute.getValue(), output);
        write(output, "\"");
    }

    private static void writeText(String value, ByteArrayOutputStream output) {
        if (value == null) {
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            switch (character) {
                case '&' -> write(output, "&amp;");
                case '<' -> write(output, "&lt;");
                case '>' -> write(output, "&gt;");
                case '\r' -> write(output, "&#xD;");
                default -> write(output, String.valueOf(character));
            }
        }
    }

    private static void writeAttributeValue(String value, ByteArrayOutputStream output) {
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            switch (character) {
                case '&' -> write(output, "&amp;");
                case '<' -> write(output, "&lt;");
                case '"' -> write(output, "&quot;");
                case '\t' -> write(output, "&#x9;");
                case '\n' -> write(output, "&#xA;");
                case '\r' -> write(output, "&#xD;");
                default -> write(output, String.valueOf(character));
            }
        }
    }

    private static void write(ByteArrayOutputStream output, String value) {
        output.writeBytes(value.getBytes(StandardCharsets.UTF_8));
    }
}
