package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.tenant.TenantContext;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;

class ArchiveLabelServiceTest {

    private static final String SECRET = "archive-label-unit-test-secret-32bytes!!";
    private static final long TENANT_ID = 7L;
    private static final long ARCHIVE_ID = 8L;

    private ArchiveService archiveService;
    private ArchiveLabelService service;
    private OpArchive archive;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT_ID);
        archiveService = mock(ArchiveService.class);
        service = new ArchiveLabelService(archiveService, new ArchiveCryptoService("legacy"));
        ReflectionTestUtils.setField(service, "frontendBaseUrl", "http://localhost:8097/");
        ReflectionTestUtils.setField(service, "expireDays", 365L);
        ReflectionTestUtils.setField(service, "secret", SECRET);
        archive = new OpArchive();
        archive.setId(ARCHIVE_ID);
        archive.setArchiveNo("AR-2026-0008");
        archive.setArchiveType("VOUCHER");
        archive.setTitle("审计演示案卷");
        archive.setArchiveYear(2026);
        archive.setCarrierType("PAPER");
        archive.setAreaName("一号库房");
        archive.setShelfCode("A-03-02-15");
        archive.setRowNo(3);
        archive.setColNo(2);
        archive.setLayerNo(15);
        archive.setBoxNo("BX-2026-008");
        when(archiveService.getById(ARCHIVE_ID)).thenReturn(archive);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void createsReadableCode128AndSignedQrThatResolvesToSameArchive() throws Exception {
        ArchiveLabelService.ArchiveLabel label = service.createLabel(ARCHIVE_ID);

        assertEquals("AR-2026-0008", decode(label.barcodeImage(), BarcodeFormat.CODE_128).getText());
        String qrText = decode(label.qrImage(), BarcodeFormat.QR_CODE).getText();
        assertEquals(label.qrText(), qrText);
        assertTrue(qrText.startsWith("http://localhost:8097/#/lifecycle?scan=ASV1."));
        assertTrue(label.location().contains("一号库房"));
        assertTrue(label.location().contains("A-03-02-15"));
        assertTrue(label.location().contains("盒 BX-2026-008"));
        assertSame(archive, service.resolveScan(tokenFrom(label)));
    }

    @Test
    void dualModeWritesSmTokenAndAcceptsBothTokenVersions() {
        ArchiveLabelService.ArchiveLabel legacyLabel = service.createLabel(ARCHIVE_ID);
        ArchiveLabelService dual = serviceFor("dual");
        ArchiveLabelService.ArchiveLabel smLabel = dual.createLabel(ARCHIVE_ID);

        assertTrue(legacyLabel.qrText().contains("scan=ASV1."));
        assertTrue(smLabel.qrText().contains("scan=ASV2."));
        assertSame(archive, dual.resolveScan(tokenFrom(legacyLabel)));
        assertSame(archive, dual.resolveScan(tokenFrom(smLabel)));
    }

    @Test
    void singleAlgorithmModesRejectOtherTokenFamily() {
        ArchiveLabelService.ArchiveLabel legacyLabel = service.createLabel(ARCHIVE_ID);
        ArchiveLabelService dual = serviceFor("dual");
        ArchiveLabelService.ArchiveLabel smLabel = dual.createLabel(ARCHIVE_ID);
        ArchiveLabelService sm = serviceFor("sm");

        assertThrows(BizException.class, () -> service.resolveScan(tokenFrom(smLabel)));
        assertThrows(BizException.class, () -> sm.resolveScan(tokenFrom(legacyLabel)));
        assertSame(archive, sm.resolveScan(tokenFrom(smLabel)));
    }

    @Test
    void rejectsTamperedTokenWithoutLoadingArchive() {
        ArchiveLabelService.ArchiveLabel label = service.createLabel(ARCHIVE_ID);
        String token = tokenFrom(label);
        char replacement = token.charAt(token.length() - 2) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, token.length() - 2) + replacement + token.charAt(token.length() - 1);
        clearInvocations(archiveService);

        assertThrows(BizException.class, () -> service.resolveScan(tampered));
        verify(archiveService, never()).getById(ARCHIVE_ID);
    }

    @Test
    void rejectsTokenFromAnotherTenant() {
        ArchiveLabelService.ArchiveLabel label = service.createLabel(ARCHIVE_ID);
        clearInvocations(archiveService);
        TenantContext.set(TENANT_ID + 1);

        assertThrows(BizException.class, () -> service.resolveScan(tokenFrom(label)));
        verify(archiveService, never()).getById(ARCHIVE_ID);
    }

    @Test
    void rejectsExpiredToken() {
        String token = ReflectionTestUtils.invokeMethod(service, "signToken", ARCHIVE_ID, TENANT_ID,
                Instant.now().minusSeconds(60).getEpochSecond(), archive.getArchiveNo());

        assertThrows(BizException.class, () -> service.resolveScan(token));
        verify(archiveService, never()).getById(ARCHIVE_ID);
    }

    @Test
    void rejectsLabelAfterArchiveNumberChanges() {
        ArchiveLabelService.ArchiveLabel label = service.createLabel(ARCHIVE_ID);
        archive.setArchiveNo("AR-2026-0009");

        assertThrows(BizException.class, () -> service.resolveScan(tokenFrom(label)));
    }

    @Test
    void rejectsMalformedToken() {
        assertThrows(BizException.class, () -> service.resolveScan("ASV1.invalid"));
        verify(archiveService, never()).getById(ARCHIVE_ID);
    }

    private ArchiveLabelService serviceFor(String mode) {
        ArchiveLabelService result = new ArchiveLabelService(archiveService, new ArchiveCryptoService(mode));
        ReflectionTestUtils.setField(result, "frontendBaseUrl", "http://localhost:8097/");
        ReflectionTestUtils.setField(result, "expireDays", 365L);
        ReflectionTestUtils.setField(result, "secret", SECRET);
        return result;
    }

    private static String tokenFrom(ArchiveLabelService.ArchiveLabel label) {
        String query = URI.create(label.qrText()).getRawFragment().split("\\?", 2)[1];
        return URLDecoder.decode(query.substring("scan=".length()), StandardCharsets.UTF_8);
    }

    private static com.google.zxing.Result decode(String dataUri, BarcodeFormat format) throws Exception {
        byte[] png = Base64.getDecoder().decode(dataUri.substring(dataUri.indexOf(',') + 1));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(format));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        return new MultiFormatReader().decode(new BinaryBitmap(
                new HybridBinarizer(new BufferedImageLuminanceSource(image))), hints);
    }
}
