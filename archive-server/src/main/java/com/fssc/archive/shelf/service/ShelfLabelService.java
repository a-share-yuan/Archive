package com.fssc.archive.shelf.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

/**
 * 档案盒盒脊标签：Code128 盒号 + 二维码定位链接。
 */
@Service
public class ShelfLabelService {

    private final ArArchiveBoxMapper boxMapper;
    private final ArShelfMapper shelfMapper;
    private final String frontendBaseUrl;

    public ShelfLabelService(
            ArArchiveBoxMapper boxMapper,
            ArShelfMapper shelfMapper,
            @Value("${archive.scan.frontend-base-url:http://127.0.0.1:8097}") String frontendBaseUrl) {
        this.boxMapper = boxMapper;
        this.shelfMapper = shelfMapper;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    public BoxLabel createBoxLabel(Long boxId) {
        ArArchiveBox box = boxId == null ? null : boxMapper.selectById(boxId);
        if (box == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "档案盒不存在：" + boxId);
        }
        String boxNo = box.getBoxNo() == null ? "" : box.getBoxNo().trim();
        if (boxNo.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "盒号尚未生成，不能打印盒标签");
        }
        ArShelf shelf = box.getShelfId() == null ? null : shelfMapper.selectById(box.getShelfId());
        String qrText = frontendBaseUrl.trim().replaceAll("/+$", "")
                + "/#/shelf?boxNo=" + URLEncoder.encode(boxNo, StandardCharsets.UTF_8);
        try {
            Map<EncodeHintType, Object> barcodeHints = new EnumMap<>(EncodeHintType.class);
            barcodeHints.put(EncodeHintType.MARGIN, 8);
            String barcodeImage = pngDataUri(encode(boxNo, BarcodeFormat.CODE_128, 720, 170, barcodeHints));
            Map<EncodeHintType, Object> qrHints = new EnumMap<>(EncodeHintType.class);
            qrHints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            qrHints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
            qrHints.put(EncodeHintType.MARGIN, 2);
            String qrImage = pngDataUri(encode(qrText, BarcodeFormat.QR_CODE, 420, 420, qrHints));
            return new BoxLabel(boxNo, box.getArchiveYear(), box.getArchiveType(),
                    box.getStatus(), box.getVolumeCount(), shelf == null ? box.getShelfCode() : shelf.getShelfCode(),
                    shelf == null ? null : shelf.getAreaName(), shelf == null ? null : shelf.getRowNo(),
                    shelf == null ? null : shelf.getColNo(), shelf == null ? null : shelf.getLayerNo(),
                    barcodeImage, qrText, qrImage);
        } catch (IOException | RuntimeException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "盒标签生成失败，请稍后重试");
        }
    }

    private static BitMatrix encode(String content, BarcodeFormat format, int width, int height,
                                    Map<EncodeHintType, ?> hints) {
        try {
            return new MultiFormatWriter().encode(content, format, width, height, hints);
        } catch (WriterException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "盒标签生成失败，请稍后重试");
        }
    }

    private static String pngDataUri(BitMatrix matrix) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        }
    }

    public record BoxLabel(String boxNo, Integer archiveYear, String archiveType, String status,
                           Integer volumeCount, String shelfCode, String areaName, Integer rowNo,
                           Integer colNo, Integer layerNo, String barcodeImage, String qrText,
                           String qrImage) {
    }
}
