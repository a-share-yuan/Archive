package com.fssc.archive.trust;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.bouncycastle.crypto.signers.SM2Signer;
import org.bouncycastle.jcajce.provider.asymmetric.util.ECUtil;
import org.bouncycastle.util.encoders.Hex;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

@Component
public class OfdSignatureVerifier {

    private static final long MAX_ENTRY_SIZE = 64L * 1024 * 1024;
    private static final long MAX_TOTAL_SIZE = 256L * 1024 * 1024;

    public SignatureCheck verify(byte[] ofd, TrustStoreService trustStore) {
        try {
            Map<String, byte[]> entries = readEntries(ofd);
            List<String> signatureFiles = entries.keySet().stream()
                    .filter(name -> name.toLowerCase().endsWith(".xml"))
                    .filter(name -> name.contains("/Signs/") || name.startsWith("Signs/"))
                    .sorted()
                    .toList();
            if (signatureFiles.isEmpty()) {
                return new SignatureCheck(SignatureCheck.UNSIGNED, "OFD 无电子签章");
            }
            List<String> notes = new ArrayList<>();
            boolean untrusted = false;
            for (String name : signatureFiles) {
                SignatureCheck check = verifySignature(name, entries, trustStore);
                notes.add(check.message());
                untrusted |= SignatureCheck.WARN.equals(check.status());
            }
            return new SignatureCheck(untrusted ? SignatureCheck.WARN : SignatureCheck.PASS,
                    String.join("；", notes));
        } catch (OfdException ex) {
            return new SignatureCheck(SignatureCheck.FAIL, ex.getMessage());
        } catch (Exception ex) {
            return new SignatureCheck(SignatureCheck.FAIL, "OFD 验签失败：" + concise(ex));
        }
    }

    private SignatureCheck verifySignature(String signatureFile, Map<String, byte[]> entries,
                                            TrustStoreService trustStore) throws Exception {
        Document document = parse(entries.get(signatureFile));
        Element root = document.getDocumentElement();
        if (!"Sign".equals(localName(root))) {
            return new SignatureCheck(SignatureCheck.WARN, "跳过非签章 XML：" + signatureFile);
        }
        Element signedInfo = first(root, "SignedInfo");
        Element signatureValue = first(root, "SignatureValue");
        if (signedInfo == null || signatureValue == null || signatureValue.getTextContent().isBlank()) {
            throw new OfdException("OFD 签章缺少 SignedInfo 或 SignatureValue");
        }
        verifyReferences(signedInfo, entries);
        byte[] canonicalInfo = InclusiveCanonicalizer.canonicalize(signedInfo);
        byte[] rawSignature = Base64.getDecoder().decode(signatureValue.getTextContent().trim());
        String directory = signatureFile.substring(0, signatureFile.lastIndexOf('/') + 1);
        List<X509Certificate> certificates = loadCertificates(entries.get(directory + "SignedValue.dat"));
        if (certificates.isEmpty()) {
            throw new OfdException("OFD 签章缺少 SignedValue.dat 证书");
        }
        String algorithm = value(signedInfo, "SignatureAlgID");
        X509Certificate matched = null;
        for (X509Certificate certificate : certificates) {
            if (verifyRawSignature(algorithm, certificate, canonicalInfo, rawSignature)) {
                matched = certificate;
                break;
            }
        }
        if (matched == null) {
            throw new OfdException("OFD 签章签名值校验失败，文件可能被篡改");
        }
        try {
            trustStore.validateSigner(matched, certificates);
        } catch (GeneralSecurityException ex) {
            return new SignatureCheck(SignatureCheck.WARN,
                    "OFD 密码学签名有效，但证书链未通过可信验证：" + concise(ex));
        }
        return new SignatureCheck(SignatureCheck.PASS,
                "OFD 签章验证通过（" + matched.getSubjectX500Principal().getName() + "）");
    }

    private void verifyReferences(Element signedInfo, Map<String, byte[]> entries) throws Exception {
        NodeList references = signedInfo.getElementsByTagNameNS("*", "Reference");
        if (references.getLength() == 0) {
            throw new OfdException("OFD SignedInfo 未声明被签文件");
        }
        for (int i = 0; i < references.getLength(); i++) {
            Element reference = (Element) references.item(i);
            String uri = value(reference, "FileURI");
            String normalized = normalizeEntry(uri);
            byte[] content = entries.get(normalized);
            if (content == null) {
                throw new OfdException("OFD 签名引用文件不存在：" + normalized);
            }
            String digestAlgorithm = value(reference, "DigestMethod");
            byte[] expected = Base64.getDecoder().decode(value(reference, "DigestValue"));
            byte[] actual = digest(digestAlgorithm, content);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw new OfdException("OFD 签名引用摘要不匹配：" + normalized);
            }
        }
    }

    private boolean verifyRawSignature(String algorithm, X509Certificate certificate,
                                       byte[] data, byte[] signature) throws Exception {
        String normalized = algorithm == null ? "" : algorithm.toLowerCase();
        try {
            if (normalized.contains("sm2") || normalized.contains("1.2.156.10197.1.501")) {
                SM2Signer verifier = new SM2Signer();
                verifier.init(false, ECUtil.generatePublicKeyParameter(certificate.getPublicKey()));
                verifier.update(data, 0, data.length);
                return verifier.verifySignature(signature);
            }
            if (normalized.contains("rsa")) {
                String withDigest = normalized.contains("sha1") ? "SHA1withRSA" : "SHA256withRSA";
                Signature verifier = Signature.getInstance(withDigest, "BC");
                verifier.initVerify(certificate.getPublicKey());
                verifier.update(data);
                return verifier.verify(signature);
            }
            if (normalized.contains("ecdsa")) {
                Signature verifier = Signature.getInstance("SHA256withECDSA", "BC");
                verifier.initVerify(certificate.getPublicKey());
                verifier.update(data);
                return verifier.verify(signature);
            }
        } catch (GeneralSecurityException ignored) {
            return false;
        }
        return false;
    }

    private List<X509Certificate> loadCertificates(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length == 0) {
            return List.of();
        }
        CertificateFactory factory = CertificateFactory.getInstance("X.509", "BC");
        Collection<? extends java.security.cert.Certificate> certificates;
        try (ByteArrayInputStream input = new ByteArrayInputStream(bytes)) {
            certificates = factory.generateCertificates(input);
        }
        return certificates.stream().map(cert -> (X509Certificate) cert).toList();
    }

    private static Map<String, byte[]> readEntries(byte[] ofd) throws Exception {
        Map<String, byte[]> entries = new HashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(ofd))) {
            ZipEntry entry;
            int count = 0;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > 10000) {
                    throw new OfdException("OFD 压缩包条目过多");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                String name = normalizeEntry(entry.getName());
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                long size = 0;
                while ((read = zip.read(buffer)) != -1) {
                    size += read;
                    total += read;
                    if (size > MAX_ENTRY_SIZE || total > MAX_TOTAL_SIZE) {
                        throw new OfdException("OFD 压缩包超出验签大小限制");
                    }
                    output.write(buffer, 0, read);
                }
                entries.put(name, output.toByteArray());
            }
        }
        return entries;
    }

    private static Document parse(byte[] xml) throws Exception {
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
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private static byte[] digest(String algorithm, byte[] content) throws Exception {
        String normalized = algorithm == null ? "" : algorithm.toLowerCase();
        if (normalized.contains("sm3") || normalized.contains("1.2.156.10197.1.401")) {
            org.bouncycastle.crypto.digests.SM3Digest digest = new org.bouncycastle.crypto.digests.SM3Digest();
            digest.update(content, 0, content.length);
            byte[] result = new byte[digest.getDigestSize()];
            digest.doFinal(result, 0);
            return result;
        }
        return MessageDigest.getInstance(normalized.contains("sha1") ? "SHA-1" : "SHA-256").digest(content);
    }

    private static String normalizeEntry(String raw) throws Exception {
        if (raw == null || raw.isBlank()) {
            throw new OfdException("OFD 签名引用路径为空");
        }
        String decoded = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        String normalized = decoded.replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.contains("../") || normalized.contains("..\\") || normalized.contains("\0")) {
            throw new OfdException("OFD 签名引用路径越界");
        }
        return normalized;
    }

    private static Element first(Element parent, String name) {
        NodeList nodes = parent.getElementsByTagNameNS("*", name);
        return nodes.getLength() == 0 ? null : (Element) nodes.item(0);
    }

    private static String value(Element parent, String name) {
        if (parent.hasAttribute(name)) {
            return parent.getAttribute(name);
        }
        Element child = first(parent, name);
        return child == null ? "" : child.getTextContent().trim();
    }

    private static String localName(Element element) {
        return element.getLocalName() == null ? element.getTagName() : element.getLocalName();
    }

    private static String concise(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.length() > 300 ? ex.getClass().getSimpleName() : message;
    }

    private static final class OfdException extends GeneralSecurityException {
        OfdException(String message) {
            super(message);
        }
    }
}
