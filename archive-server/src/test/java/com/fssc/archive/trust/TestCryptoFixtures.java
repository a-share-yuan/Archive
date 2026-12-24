package com.fssc.archive.trust;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInfoGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.DigestCalculatorProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponseGenerator;
import org.bouncycastle.tsp.TimeStampTokenGenerator;
import org.bouncycastle.util.Store;

final class TestCryptoFixtures {

    private static final int PDF_CONTENT_BYTES = 8192;

    static {
        if (java.security.Security.getProvider("BC") == null) {
            java.security.Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
        }
    }

    private TestCryptoFixtures() {
    }

    record IssuedKey(PrivateKey privateKey, X509Certificate certificate) {
    }

    record RootAndLeaf(IssuedKey root, IssuedKey leaf) {
    }

    static RootAndLeaf createRootAndLeaf(boolean tsa) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair rootKeys = generator.generateKeyPair();
        KeyPair leafKeys = generator.generateKeyPair();
        Date now = Date.from(Instant.now());
        Date notBefore = new Date(now.getTime() - 86_400_000L);
        Date notAfter = new Date(now.getTime() + 86_400_000L);
        X500Name rootName = new X500Name("CN=Archive Test Root");
        X500Name leafName = new X500Name("CN=Archive Test " + (tsa ? "TSA" : "Signer"));
        JcaX509v3CertificateBuilder rootBuilder = new JcaX509v3CertificateBuilder(
                rootName, positiveSerial(), notBefore, notAfter, rootName, rootKeys.getPublic());
        rootBuilder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
        rootBuilder.addExtension(Extension.keyUsage, true,
                new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        X509Certificate root = signCertificate(rootBuilder, rootKeys.getPrivate());
        JcaX509v3CertificateBuilder leafBuilder = new JcaX509v3CertificateBuilder(
                rootName, positiveSerial(), notBefore, notAfter, leafName, leafKeys.getPublic());
        leafBuilder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
        leafBuilder.addExtension(Extension.keyUsage, true,
                new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyEncipherment));
        if (tsa) {
            leafBuilder.addExtension(Extension.extendedKeyUsage, true,
                    new ExtendedKeyUsage(KeyPurposeId.id_kp_timeStamping));
        }
        X509Certificate leaf = signCertificate(leafBuilder, rootKeys.getPrivate());
        return new RootAndLeaf(new IssuedKey(rootKeys.getPrivate(), root),
                new IssuedKey(leafKeys.getPrivate(), leaf));
    }

    static byte[] timestampResponse(RootAndLeaf keys, BigInteger nonce, BigInteger serial,
                                    Date issuedAt) throws Exception {
        TimeStampRequestGenerator generator = new TimeStampRequestGenerator(
                new org.bouncycastle.operator.DefaultDigestAlgorithmIdentifierFinder());
        generator.setCertReq(true);
        org.bouncycastle.tsp.TimeStampRequest request = generator.generate(
                NISTObjectIdentifiers.id_sha256, new byte[32], nonce);
        DigestCalculatorProvider digests = new JcaDigestCalculatorProviderBuilder().setProvider("BC").build();
        SignerInfoGenerator signer = new JcaSignerInfoGeneratorBuilder(digests).build(
                new JcaContentSignerBuilder("SHA256withRSA").setProvider("BC").build(keys.leaf().privateKey()),
                holder(keys.leaf().certificate()));
        TimeStampTokenGenerator tokenGenerator = new TimeStampTokenGenerator(
                signer, digests.get(new AlgorithmIdentifier(NISTObjectIdentifiers.id_sha256)),
                NISTObjectIdentifiers.id_sha256);
        X509CertificateHolder root = holder(keys.root().certificate());
        X509CertificateHolder leaf = holder(keys.leaf().certificate());
        tokenGenerator.addCertificates(new org.bouncycastle.util.CollectionStore<>(List.of(root, leaf)));
        TimeStampResponseGenerator responseGenerator = new TimeStampResponseGenerator(
                tokenGenerator, java.util.Set.of(NISTObjectIdentifiers.id_sha256.getId()));
        return responseGenerator.generateGrantedResponse(request, serial, issuedAt).getEncoded();
    }

    static byte[] signedPdf(RootAndLeaf keys) throws Exception {
        byte[] template = signedPdfTemplate();
        byte[] pdf = template.clone();
        int contentsStart = indexOf(pdf, "<" + "0".repeat(PDF_CONTENT_BYTES * 2) + ">") + 1;
        int contentsEnd = contentsStart + PDF_CONTENT_BYTES * 2;
        int rangeOne = indexOf(pdf, "0000000000");
        int rangeTwo = indexOf(pdf, "0000000000", rangeOne + 10);
        int rangeThree = indexOf(pdf, "0000000000", rangeTwo + 10);
        byte[] firstRange = String.format("%010d", contentsStart).getBytes(StandardCharsets.US_ASCII);
        byte[] secondRange = String.format("%010d", contentsEnd).getBytes(StandardCharsets.US_ASCII);
        byte[] thirdRange = String.format("%010d", pdf.length - contentsEnd).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(firstRange, 0, pdf, rangeOne, 10);
        System.arraycopy(secondRange, 0, pdf, rangeTwo, 10);
        System.arraycopy(thirdRange, 0, pdf, rangeThree, 10);
        byte[] signedContent = new byte[contentsStart + pdf.length - contentsEnd];
        System.arraycopy(pdf, 0, signedContent, 0, contentsStart);
        System.arraycopy(pdf, contentsEnd, signedContent, contentsStart, pdf.length - contentsEnd);
        byte[] cms = cms(keys, signedContent);
        if (cms.length > PDF_CONTENT_BYTES) {
            throw new IllegalStateException("Test CMS exceeds reserved PDF signature contents");
        }
        byte[] encoded = hex(cms);
        for (int i = 0; i < PDF_CONTENT_BYTES * 2; i++) {
            pdf[contentsStart + i] = i < encoded.length ? encoded[i] : (byte) '0';
        }
        try (PDDocument ignored = Loader.loadPDF(pdf)) {
            return pdf;
        }
    }

    static byte[] tamperPdfText(byte[] pdf) {
        byte[] result = pdf.clone();
        int offset = indexOf(result, "Original");
        if (offset < 0) {
            throw new IllegalStateException("PDF fixture text not found");
        }
        byte[] replacement = "Tampered".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(replacement, 0, result, offset, replacement.length);
        return result;
    }

    static byte[] unsignedPdf() throws Exception {
        byte[] pdf = minimalPdf();
        try (PDDocument ignored = Loader.loadPDF(pdf)) {
            return pdf;
        }
    }

    static byte[] signedOfd(RootAndLeaf keys) throws Exception {
        byte[] content = "<OFD>Original</OFD>".getBytes(StandardCharsets.UTF_8);
        String digest = Base64.getEncoder().encodeToString(
                java.security.MessageDigest.getInstance("SHA-256").digest(content));
        String signedInfo = "<SignedInfo a=\"1\" z=\"2\"><SignatureAlgID>RSA</SignatureAlgID>"
                + "<References><Reference FileURI=\"OFD.xml\"><DigestMethod>SHA-256</DigestMethod>"
                + "<DigestValue>" + digest + "</DigestValue></Reference></References></SignedInfo>";
        java.security.Signature signer = java.security.Signature.getInstance("SHA256withRSA", "BC");
        signer.initSign(keys.leaf().privateKey());
        signer.update(signedInfo.getBytes(StandardCharsets.UTF_8));
        String signXml = "<Sign>" + signedInfo + "<SignatureValue>"
                + Base64.getEncoder().encodeToString(signer.sign()) + "</SignatureValue></Sign>";
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("OFD.xml", content);
        entries.put("Doc_0/Signs/Sign_0.xml", signXml.getBytes(StandardCharsets.UTF_8));
        entries.put("Doc_0/Signs/SignedValue.dat",
                pem(keys.leaf().certificate(), keys.root().certificate()).getBytes(StandardCharsets.US_ASCII));
        return zip(entries);
    }

    static byte[] tamperOfdContent(byte[] ofd) throws Exception {
        Map<String, byte[]> entries = unzip(ofd);
        entries.put("OFD.xml", "<OFD>Tampered</OFD>".getBytes(StandardCharsets.UTF_8));
        return zip(entries);
    }

    static String pem(X509Certificate... certificates) throws Exception {
        StringBuilder result = new StringBuilder();
        Base64.Encoder encoder = Base64.getMimeEncoder(64, new byte[] {'\n'});
        for (X509Certificate certificate : certificates) {
            result.append("-----BEGIN CERTIFICATE-----\n")
                    .append(encoder.encodeToString(certificate.getEncoded()))
                    .append("\n-----END CERTIFICATE-----\n");
        }
        return result.toString();
    }

    private static byte[] cms(RootAndLeaf keys, byte[] content) throws Exception {
        DigestCalculatorProvider digests = new JcaDigestCalculatorProviderBuilder().setProvider("BC").build();
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        SignerInfoGenerator signer = new JcaSignerInfoGeneratorBuilder(digests).build(
                new JcaContentSignerBuilder("SHA256withRSA").setProvider("BC").build(keys.leaf().privateKey()),
                holder(keys.leaf().certificate()));
        generator.addSignerInfoGenerator(signer);
        generator.addCertificate(holder(keys.leaf().certificate()));
        generator.addCertificate(holder(keys.root().certificate()));
        CMSSignedData data = generator.generate(new CMSProcessableByteArray(content), true);
        return data.getEncoded();
    }

    private static X509CertificateHolder holder(X509Certificate certificate) throws Exception {
        return new X509CertificateHolder(certificate.getEncoded());
    }

    private static X509Certificate signCertificate(JcaX509v3CertificateBuilder builder, PrivateKey key)
            throws Exception {
        return new JcaX509CertificateConverter().setProvider("BC").getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withRSA").setProvider("BC").build(key)));
    }

    private static BigInteger positiveSerial() {
        return new BigInteger(64, new SecureRandom()).max(BigInteger.ONE);
    }

    private static byte[] signedPdfTemplate() throws Exception {
        String content = "BT /F1 12 Tf 72 720 Td (Original) Tj ET";
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R /AcroForm 5 0 R >>");
        objects.add("<< /Type /Pages /Kids [3 0 R] /Count 1 >>");
        objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
                + "/Resources << /Font << /Helv 6 0 R >> >> /Contents 4 0 R /Annots [7 0 R] >>");
        objects.add("<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream");
        objects.add("<< /Fields [7 0 R] /SigFlags 3 /DA (/Helv 0 Tf 0 g) "
                + "/DR << /Font << /Helv 6 0 R >> >> >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
        objects.add("<< /Type /Annot /Subtype /Widget /FT /Sig /T (Signature1) "
                + "/Rect [72 650 250 690] /F 4 /P 3 0 R /V 8 0 R >>");
        objects.add("<< /Type /Sig /Filter /Adobe.PPKLite /SubFilter /adbe.pkcs7.detached "
                + "/ByteRange [0 0000000000 0000000000 0000000000] /Contents <"
                + "0".repeat(PDF_CONTENT_BYTES * 2)
                + "> /Reason (Archive test) >>");
        return pdf(objects);
    }

    private static byte[] minimalPdf() throws Exception {
        String content = "BT /F1 12 Tf 72 720 Td (Original) Tj ET";
        List<String> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
                        + "/Resources << /Font << /Helv 5 0 R >> >> /Contents 4 0 R >>",
                "<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
        return pdf(objects);
    }

    private static byte[] pdf(List<String> objects) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write("%PDF-1.7\n%\u00e2\u00e3\u00cf\u00d3\n".getBytes(StandardCharsets.ISO_8859_1));
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(output.size());
            output.write((i + 1 + " 0 obj\n" + objects.get(i) + "\nendobj\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
        }
        int xref = output.size();
        output.write(("xref\n0 " + (objects.size() + 1) + "\n").getBytes(StandardCharsets.US_ASCII));
        output.write("0000000000 65535 f \n".getBytes(StandardCharsets.US_ASCII));
        for (int offset : offsets) {
            output.write(String.format("%010d 00000 n \n", offset).getBytes(StandardCharsets.US_ASCII));
        }
        output.write(("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n"
                + xref + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
        return output.toByteArray();
    }

    private static byte[] hex(byte[] value) {
        return org.bouncycastle.util.encoders.Hex.toHexString(value).getBytes(StandardCharsets.US_ASCII);
    }

    private static int indexOf(byte[] value, String token) {
        return indexOf(value, token, 0);
    }

    private static int indexOf(byte[] value, String token, int from) {
        byte[] pattern = token.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = from; i <= value.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (value[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static byte[] zip(Map<String, byte[]> entries) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private static Map<String, byte[]> unzip(byte[] bytes) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                zip.transferTo(output);
                entries.put(entry.getName(), output.toByteArray());
            }
        }
        return entries;
    }
}
