package com.fssc.archive.evidence.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveLocalFileService;
import com.fssc.archive.document.service.ArchiveSearchIndexService;
import com.fssc.archive.evidence.entity.ArEvidenceDownload;
import com.fssc.archive.evidence.entity.ArEvidencePackage;
import com.fssc.archive.evidence.mapper.ArEvidenceDownloadMapper;
import com.fssc.archive.evidence.mapper.ArEvidencePackageMapper;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.voucher.service.VoucherTraceService;

class EvidencePackageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void downloadedPdfContainsEmbeddedChineseWatermarkWithoutChangingSource() throws Exception {
        Path packageDir = Files.createDirectory(tempDir.resolve("PKG-TEST"));
        Path sourcePdf = packageDir.resolve("凭证.pdf");
        createPdf(sourcePdf);

        ArEvidencePackage pkg = new ArEvidencePackage();
        pkg.setId(1L);
        pkg.setPackageNo("PKG-TEST");
        pkg.setPackageName("审计取证包");
        pkg.setFilePath(packageDir.toString());
        pkg.setItemCount(1);
        pkg.setFileCount(1);

        ArEvidencePackageMapper packageMapper = mock(ArEvidencePackageMapper.class);
        ArEvidenceDownloadMapper downloadMapper = mock(ArEvidenceDownloadMapper.class);
        when(packageMapper.selectOne(any())).thenReturn(pkg);
        EvidencePackageService service = new EvidencePackageService(packageMapper, downloadMapper,
                mock(OpArchiveMapper.class), mock(OpArchiveItemMapper.class),
                mock(AccountingSystemPort.class), mock(VoucherTraceService.class),
                mock(ArchiveLocalFileService.class), mock(ArchiveSearchIndexService.class),
                new EvidencePdfWatermarker());
        ReflectionTestUtils.setField(service, "evidenceDir", tempDir.toString());

        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        service.printPackage(pkg.getPackageNo(), zipBytes, "auditor", "审计员", "税务检查", null);

        byte[] downloadedPdf = null;
        try (ZipInputStream zip = new ZipInputStream(
                new ByteArrayInputStream(zipBytes.toByteArray()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().endsWith(".pdf")) {
                    downloadedPdf = zip.readAllBytes();
                }
            }
        }
        assertTrue(downloadedPdf != null && downloadedPdf.length > 0);
        try (PDDocument document = Loader.loadPDF(downloadedPdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            String compactText = text.replaceAll("\\s+", "");
            assertTrue(compactText.contains("受控调阅材料"));
            assertTrue(compactText.contains("调阅人：审计员（auditor）"));
            assertTrue(compactText.contains("调阅用途：税务检查"));
            for (int page = 0; page < document.getNumberOfPages(); page++) {
                stripper.setStartPage(page + 1);
                stripper.setEndPage(page + 1);
                assertTrue(stripper.getText(document).replaceAll("\\s+", "").contains("受控调阅材料"));
                boolean embeddedChineseFont = false;
                for (var name : document.getPage(page).getResources().getFontNames()) {
                    var font = document.getPage(page).getResources().getFont(name);
                    if (font instanceof PDType0Font type0 && type0.isEmbedded()) {
                        embeddedChineseFont = true;
                        break;
                    }
                }
                assertTrue(embeddedChineseFont);

                List<TextPosition> positions = new ArrayList<>();
                PDFTextStripper collector = new PDFTextStripper() {
                    @Override
                    protected void processTextPosition(TextPosition position) {
                        positions.add(position);
                    }
                };
                collector.setStartPage(page + 1);
                collector.setEndPage(page + 1);
                collector.getText(document);
                var mediaBox = document.getPage(page).getMediaBox();
                int chineseGlyphs = 0;
                for (TextPosition position : positions) {
                    if (position.getUnicode().codePointAt(0) < 0x2E80) {
                        continue;
                    }
                    chineseGlyphs++;
                    assertTrue(position.getXDirAdj() >= mediaBox.getLowerLeftX()
                                    && position.getYDirAdj() >= mediaBox.getLowerLeftY()
                                    && position.getXDirAdj() + position.getWidthDirAdj()
                                    <= mediaBox.getUpperRightX() + 1f
                                    && position.getYDirAdj() + position.getHeightDir()
                                    <= mediaBox.getUpperRightY() + 1f,
                            "水印文字必须完整落在页面内");
                }
                assertTrue(chineseGlyphs > 0);
            }
        }
        try (PDDocument original = Loader.loadPDF(Files.readAllBytes(sourcePdf))) {
            assertFalse(new PDFTextStripper().getText(original).contains("受控调阅材料"));
        }

        Path legacyStatement = packageDir.resolve("00_受控水印说明.txt");
        Files.writeString(legacyStatement, "旧包目录遗留说明");
        ByteArrayOutputStream secondZip = new ByteArrayOutputStream();
        service.printPackage(pkg.getPackageNo(), secondZip, "auditor", "审计员", "税务检查", null);
        var entryNames = new java.util.HashSet<String>();
        int watermarkStatements = 0;
        try (ZipInputStream zip = new ZipInputStream(
                new ByteArrayInputStream(secondZip.toByteArray()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                assertTrue(entryNames.add(entry.getName()), "ZIP 条目不得重复：" + entry.getName());
                if (entry.getName().equals("00_受控水印说明.txt")) {
                    watermarkStatements++;
                }
            }
        }
        assertEquals(1, watermarkStatements);
        assertTrue(Files.exists(legacyStatement));
        assertEquals("旧包目录遗留说明", Files.readString(legacyStatement));
        verify(downloadMapper, times(2)).insert(any(ArEvidenceDownload.class));

        // 包内清单（manifest.json / catalog.txt）不是证据本体：留痕件数必须与「入包文件数」同口径，
        // 否则同一包会出现「入包 2 件、留痕 4 件」两个数字互相打脸。
        Files.writeString(packageDir.resolve("manifest.json"), "{}");
        Files.writeString(packageDir.resolve("catalog.txt"), "目录");
        ByteArrayOutputStream thirdZip = new ByteArrayOutputStream();
        service.printPackage(pkg.getPackageNo(), thirdZip, "auditor", "审计员", "税务检查", null);
        ArgumentCaptor<ArEvidenceDownload> captor = ArgumentCaptor.forClass(ArEvidenceDownload.class);
        verify(downloadMapper, times(3)).insert(captor.capture());
        assertEquals(1, captor.getAllValues().get(2).getFileCount(),
                "下载留痕只数电子件，不含 manifest.json / catalog.txt");
    }

    private static void createPdf(Path path) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int page = 0; page < 2; page++) {
                PDPage pdfPage = new PDPage();
                document.addPage(pdfPage);
                try (PDPageContentStream content = new PDPageContentStream(document, pdfPage)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 18);
                    content.newLineAtOffset(72, 720);
                    content.showText("Original evidence page " + (page + 1));
                    content.endText();
                }
            }
            document.save(path.toFile());
        }
    }
}
