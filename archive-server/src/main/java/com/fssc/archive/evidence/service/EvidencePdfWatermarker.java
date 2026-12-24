package com.fssc.archive.evidence.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.util.Matrix;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class EvidencePdfWatermarker {

    private static final String FONT_RESOURCE = "fonts/DroidSansFallbackFull.ttf";

    public byte[] watermark(byte[] source, String text) throws IOException {
        try (InputStream fontInput = new ClassPathResource(FONT_RESOURCE).getInputStream();
             PDDocument document = Loader.loadPDF(source)) {
            PDFont cjkFont = PDType0Font.load(document,
                    new ByteArrayInputStream(fontInput.readAllBytes()), true);
            PDFont latinFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            List<List<TextRun>> lines = normalizedLines(text).stream()
                    .map(line -> textRuns(line, cjkFont, latinFont))
                    .toList();
            if (lines.isEmpty()) {
                throw new IOException("取证包水印内容为空");
            }
            for (PDPage page : document.getPages()) {
                appendWatermark(document, page, lines);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private void appendWatermark(PDDocument document, PDPage page, List<List<TextRun>> lines)
            throws IOException {
        float width = page.getMediaBox().getWidth();
        float height = page.getMediaBox().getHeight();
        float centerX = width / 2f;
        float centerY = height / 2f;
        float maxWidth = Math.max(180f, width * 0.82f);
        float fontSize = Math.max(18f, Math.min(40f, Math.min(width, height) / 16f));
        float naturalWidth = 0f;
        for (List<TextRun> line : lines) {
            naturalWidth = Math.max(naturalWidth, widthOf(line, fontSize));
        }
        if (naturalWidth > maxWidth) {
            fontSize = Math.max(8f, fontSize * maxWidth / naturalWidth);
        }
        float lineHeight = fontSize * 1.45f;
        PDExtendedGraphicsState state = new PDExtendedGraphicsState();
        state.setNonStrokingAlphaConstant(0.2f);
        try (PDPageContentStream content = new PDPageContentStream(
                document, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
            content.saveGraphicsState();
            content.setGraphicsStateParameters(state);
            content.setNonStrokingColor(0.42f);
            double angle = Math.toRadians(28);
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            content.transform(new Matrix((float) cos, (float) sin, (float) -sin, (float) cos,
                    (float) (centerX - cos * centerX + sin * centerY),
                    (float) (centerY - sin * centerX - cos * centerY)));
            float y = centerY + (lines.size() - 1) * lineHeight / 2f;
            for (List<TextRun> line : lines) {
                float x = centerX - widthOf(line, fontSize) / 2f;
                for (TextRun run : line) {
                    content.setFont(run.font(), fontSize);
                    content.beginText();
                    content.setTextMatrix(Matrix.getTranslateInstance(x, y));
                    content.showText(run.text());
                    content.endText();
                    x += run.font().getStringWidth(run.text()) / 1000f * fontSize;
                }
                y -= lineHeight;
            }
            content.restoreGraphicsState();
        }
    }

    private static float widthOf(List<TextRun> line, float fontSize) throws IOException {
        float width = 0f;
        for (TextRun run : line) {
            width += run.font().getStringWidth(run.text()) / 1000f * fontSize;
        }
        return width;
    }

    private static List<TextRun> textRuns(String line, PDFont cjkFont, PDFont latinFont) {
        List<TextRun> runs = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        PDFont currentFont = null;
        for (int offset = 0; offset < line.length();) {
            int codePoint = line.codePointAt(offset);
            offset += Character.charCount(codePoint);
            boolean cjk = codePoint >= 0x2E80;
            boolean latin = codePoint <= 0x7E || codePoint >= 0xA0 && codePoint <= 0xFF;
            PDFont font = cjk ? cjkFont : latinFont;
            String glyph = cjk || latin ? new String(Character.toChars(codePoint)) : "?";
            if (currentFont != null && currentFont != font) {
                runs.add(new TextRun(currentFont, current.toString()));
                current.setLength(0);
            }
            currentFont = font;
            current.append(glyph);
        }
        if (currentFont != null) {
            runs.add(new TextRun(currentFont, current.toString()));
        }
        return runs;
    }

    private static List<String> normalizedLines(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.replaceAll("[\\p{Cntrl}&&[^\\r\\n]]", "")
                .split("\\R")) {
            String value = line.trim();
            if (!value.isEmpty()) {
                lines.add(value);
            }
        }
        return lines;
    }

    private record TextRun(PDFont font, String text) {
    }
}
