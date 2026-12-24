package com.fssc.archive.trust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.integration.AccountingSystemPort;

class SignatureVerificationTest {

    @TempDir
    Path tempDir;

    private static TestCryptoFixtures.RootAndLeaf keys;
    private TrustStoreService trustStore;
    private PdfSignatureVerifier pdfVerifier;
    private OfdSignatureVerifier ofdVerifier;

    @BeforeAll
    static void createKeys() throws Exception {
        keys = TestCryptoFixtures.createRootAndLeaf(false);
    }

    @BeforeEach
    void setUp() throws Exception {
        ArchiveTrustProperties properties = new ArchiveTrustProperties();
        Path root = tempDir.resolve("root.pem");
        Files.writeString(root, TestCryptoFixtures.pem(keys.root().certificate()), StandardCharsets.US_ASCII);
        properties.setTrustedCaCert(root.toString());
        trustStore = new TrustStoreService(properties);
        trustStore.reload();
        pdfVerifier = new PdfSignatureVerifier();
        ofdVerifier = new OfdSignatureVerifier();
    }

    @Test
    void validPdfPassesAndTamperedPdfFails() throws Exception {
        byte[] signed = TestCryptoFixtures.signedPdf(keys);

        SignatureCheck valid = pdfVerifier.verify(signed, trustStore);
        assertEquals(SignatureCheck.PASS, valid.status(), valid.message());
        assertEquals(SignatureCheck.FAIL,
                pdfVerifier.verify(TestCryptoFixtures.tamperPdfText(signed), trustStore).status());
    }

    @Test
    void unsignedPdfIsWarnAtArchiveBoundary() throws Exception {
        SignatureCheck check = verifyLocal("unsigned.pdf", TestCryptoFixtures.unsignedPdf());

        assertEquals(ArchiveSignatureService.WARN, check.status(), check.message());
        assertTrue(check.message().contains("无签名"), check.message());
    }

    @Test
    void validOfdPassesAndDigestTamperingFails() throws Exception {
        byte[] signed = TestCryptoFixtures.signedOfd(keys);

        SignatureCheck valid = ofdVerifier.verify(signed, trustStore);
        assertEquals(SignatureCheck.PASS, valid.status(), valid.message());
        assertEquals(SignatureCheck.FAIL,
                ofdVerifier.verify(TestCryptoFixtures.tamperOfdContent(signed), trustStore).status());
    }

    @Test
    void ofdCanonicalizationMatchesSignedFixtureBytes() throws Exception {
        byte[] signed = TestCryptoFixtures.signedOfd(keys);
        String signXml;
        try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(signed))) {
            java.util.zip.ZipEntry entry;
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().endsWith("Sign_0.xml")) {
                    zip.transferTo(output);
                    break;
                }
            }
            signXml = output.toString(StandardCharsets.UTF_8);
        }
        String expected = signXml.substring(signXml.indexOf("<SignedInfo"),
                signXml.indexOf("</SignedInfo>") + "</SignedInfo>".length());
        javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        org.w3c.dom.Document document = factory.newDocumentBuilder().parse(
                new java.io.ByteArrayInputStream(signXml.getBytes(StandardCharsets.UTF_8)));
        org.w3c.dom.Element signedInfo = (org.w3c.dom.Element) document.getElementsByTagName("SignedInfo").item(0);
        String actual = new String(InclusiveCanonicalizer.canonicalize(signedInfo), StandardCharsets.UTF_8);

        assertEquals(expected, actual);
    }

    @Test
    void unsignedOfdIsWarnAtArchiveBoundary() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("OFD.xml", "<OFD/>".getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }

        assertEquals(ArchiveSignatureService.WARN,
                verifyLocal("unsigned.ofd", output.toByteArray()).status());
    }

    @Test
    void cryptographicallyValidButUntrustedCertificatesStayWarn() throws Exception {
        ArchiveTrustProperties properties = new ArchiveTrustProperties();
        TrustStoreService emptyTrustStore = new TrustStoreService(properties);
        emptyTrustStore.reload();

        assertEquals(SignatureCheck.WARN,
                pdfVerifier.verify(TestCryptoFixtures.signedPdf(keys), emptyTrustStore).status());
        assertEquals(SignatureCheck.WARN,
                ofdVerifier.verify(TestCryptoFixtures.signedOfd(keys), emptyTrustStore).status());
    }

    @Test
    void missingCarrierIsWarnAndDisabledIsExplicit() {
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        ArchiveSignatureService service = service(new ArchiveTrustProperties(), trustStore);
        ReflectionTestUtils.setField(service, "localFilesDir", tempDir.toString());

        assertEquals(ArchiveSignatureService.WARN, service.verify(archive, List.of()).status());

        ArchiveTrustProperties disabled = new ArchiveTrustProperties();
        disabled.setEnabled(false);
        ArchiveSignatureService disabledService = service(disabled, trustStore);
        ReflectionTestUtils.setField(disabledService, "localFilesDir", tempDir.toString());
        assertEquals(ArchiveSignatureService.DISABLED, disabledService.verify(archive, List.of()).status());
    }

    private SignatureCheck verifyLocal(String fileName, byte[] bytes) throws Exception {
        Files.write(tempDir.resolve(fileName), bytes);
        ArchiveAttachment attachment = new ArchiveAttachment();
        attachment.setFileName(fileName);
        attachment.setFileUrl(fileName);
        OpArchive archive = new OpArchive();
        archive.setId(1L);
        ArchiveSignatureService service = service(new ArchiveTrustProperties(), trustStore);
        ReflectionTestUtils.setField(service, "localFilesDir", tempDir.toString());
        ArchiveSignatureService.SignatureResult result = service.verify(archive, List.of(attachment));
        return new SignatureCheck(result.status(), result.message());
    }

    private static ArchiveSignatureService service(ArchiveTrustProperties properties,
                                                   TrustStoreService trustStore) {
        return new ArchiveSignatureService(properties, trustStore, new PdfSignatureVerifier(),
                new OfdSignatureVerifier(), mock(AccountingSystemPort.class));
    }
}
