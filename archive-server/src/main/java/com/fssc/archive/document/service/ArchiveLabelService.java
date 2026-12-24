package com.fssc.archive.document.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.tenant.TenantContext;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.WriterException;

@Service
public class ArchiveLabelService {

    private static final String LEGACY_TOKEN_PREFIX = "ASV1";
    private static final String SM_TOKEN_PREFIX = "ASV2";
    private static final String LEGACY_SIGNING_DOMAIN = "archive-label-v1|";
    private static final String SM_SIGNING_DOMAIN = "archive-label-v2|";

    private final ArchiveService archiveService;
    private final ArchiveCryptoService crypto;

    @Value("${archive.scan.frontend-base-url:http://127.0.0.1:8097}")
    private String frontendBaseUrl;

    @Value("${archive.scan.expire-days:365}")
    private long expireDays;

    @Value("${archive.jwt.secret:}")
    private String secret;

    public ArchiveLabelService(ArchiveService archiveService, ArchiveCryptoService crypto) {
        this.archiveService = archiveService;
        this.crypto = crypto;
    }

    public ArchiveLabel createLabel(Long archiveId) {
        OpArchive archive = archiveService.getById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "档案不存在");
        }
        String archiveNo = archive.getArchiveNo() == null ? "" : archive.getArchiveNo().trim();
        if (archiveNo.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案编号尚未生成，不能打印卷标签");
        }
        long tenantId = TenantContext.getTenantId();
        long expiresAt = Instant.now().plusSeconds(Math.max(1, expireDays) * 86400L).getEpochSecond();
        String token = signToken(archiveId, tenantId, expiresAt, archiveNo);
        String qrText = frontendBaseUrl.trim().replaceAll("/+$", "")
                + "/#/lifecycle?scan=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        try {
            Map<EncodeHintType, Object> barcodeHints = new EnumMap<>(EncodeHintType.class);
            barcodeHints.put(EncodeHintType.MARGIN, 8);
            String barcodeImage = pngDataUri(encode(archiveNo, BarcodeFormat.CODE_128, 720, 170, barcodeHints));
            Map<EncodeHintType, Object> qrHints = new EnumMap<>(EncodeHintType.class);
            qrHints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            qrHints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
            qrHints.put(EncodeHintType.MARGIN, 2);
            String qrImage = pngDataUri(encode(qrText, BarcodeFormat.QR_CODE, 420, 420, qrHints));
            return new ArchiveLabel(archiveNo, archive.getArchiveType(), archive.getTitle(),
                    archive.getArchiveYear(), archive.getCarrierType(), locationOf(archive), archiveNo,
                    barcodeImage, qrText, qrImage,
                    LocalDate.ofInstant(Instant.ofEpochSecond(expiresAt), ZoneId.systemDefault()));
        } catch (IOException | RuntimeException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "卷标签生成失败，请稍后重试");
        }
    }

    public OpArchive resolveScan(String token) {
        ScanToken scan = verifyToken(token);
        OpArchive archive = archiveService.getById(scan.archiveId());
        if (archive == null || !scan.archiveNo().equals(archive.getArchiveNo())) {
            throw invalidToken();
        }
        return archive;
    }

    private ScanToken verifyToken(String token) {
        if (token == null || token.isBlank() || token.length() > 1024) {
            throw invalidToken();
        }
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 6) {
                throw invalidToken();
            }
            String algorithm;
            String signingDomain;
            if (LEGACY_TOKEN_PREFIX.equals(parts[0]) && crypto.acceptsLegacy()) {
                algorithm = ArchiveCryptoService.SHA256;
                signingDomain = LEGACY_SIGNING_DOMAIN;
            } else if (SM_TOKEN_PREFIX.equals(parts[0]) && crypto.acceptsSm3()) {
                algorithm = ArchiveCryptoService.SM3;
                signingDomain = SM_SIGNING_DOMAIN;
            } else {
                throw invalidToken();
            }
            long archiveId = Long.parseLong(parts[1]);
            long tenantId = Long.parseLong(parts[2]);
            long expiresAt = Long.parseLong(parts[3]);
            String archiveNo = new String(Base64.getUrlDecoder().decode(parts[4]), StandardCharsets.UTF_8);
            byte[] providedSignature = Base64.getUrlDecoder().decode(parts[5]);
            if (archiveId <= 0 || tenantId <= 0 || archiveNo.isBlank()
                    || tenantId != TenantContext.getTenantId() || expiresAt <= Instant.now().getEpochSecond()) {
                throw invalidToken();
            }
            String payload = parts[0] + "|" + archiveId + "|" + tenantId + "|" + expiresAt + "|" + archiveNo;
            byte[] expectedSignature = hmac(payload, signingDomain, algorithm);
            if (providedSignature.length != expectedSignature.length
                    || !MessageDigest.isEqual(expectedSignature, providedSignature)) {
                throw invalidToken();
            }
            return new ScanToken(archiveId, tenantId, expiresAt, archiveNo);
        } catch (BizException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw invalidToken();
        }
    }

    private String signToken(Long archiveId, long tenantId, long expiresAt, String archiveNo) {
        boolean sm = crypto.writesSm3();
        String prefix = sm ? SM_TOKEN_PREFIX : LEGACY_TOKEN_PREFIX;
        String algorithm = sm ? ArchiveCryptoService.SM3 : ArchiveCryptoService.SHA256;
        String signingDomain = sm ? SM_SIGNING_DOMAIN : LEGACY_SIGNING_DOMAIN;
        String encodedNo = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(archiveNo.getBytes(StandardCharsets.UTF_8));
        String payload = prefix + "|" + archiveId + "|" + tenantId + "|" + expiresAt + "|" + archiveNo;
        return prefix + "." + archiveId + "." + tenantId + "." + expiresAt + "." + encodedNo + "."
                + Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(hmac(payload, signingDomain, algorithm));
    }

    private byte[] hmac(String payload, String signingDomain, String algorithm) {
        if (secret == null || secret.isBlank()) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "卷标签签名密钥未配置");
        }
        String key = signingDomain + secret;
        return HexFormat.of().parseHex(crypto.hmacHex(algorithm, key, payload));
    }

    private static BitMatrix encode(String content, BarcodeFormat format, int width, int height,
                                    Map<EncodeHintType, ?> hints) {
        try {
            return new MultiFormatWriter().encode(content, format, width, height, hints);
        } catch (WriterException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "卷标签生成失败，请稍后重试");
        }
    }

    private static String pngDataUri(BitMatrix matrix) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        }
    }

    private static String locationOf(OpArchive archive) {
        List<String> parts = new ArrayList<>();
        add(parts, archive.getAreaName());
        add(parts, archive.getShelfCode() == null ? null : "货架 " + archive.getShelfCode());
        add(parts, archive.getRowNo() == null ? null : "排 " + archive.getRowNo());
        add(parts, archive.getColNo() == null ? null : "列 " + archive.getColNo());
        add(parts, archive.getLayerNo() == null ? null : "层 " + archive.getLayerNo());
        add(parts, archive.getBoxNo() == null ? null : "盒 " + archive.getBoxNo());
        add(parts, archive.getPaperLocation());
        return parts.isEmpty() ? "未分配实物库位" : String.join(" · ", parts);
    }

    private static void add(List<String> parts, String value) {
        if (value != null && !value.isBlank()) {
            parts.add(value.trim());
        }
    }

    private static BizException invalidToken() {
        return new BizException(ErrorCode.PARAM_INVALID, "卷标签无效或已过期，请重新生成");
    }

    public record ArchiveLabel(String archiveNo, String archiveType, String title, Integer archiveYear,
                               String carrierType, String location, String barcodeText,
                               String barcodeImage, String qrText, String qrImage, LocalDate expiresAt) {
    }

    private record ScanToken(long archiveId, long tenantId, long expiresAt, String archiveNo) {
    }
}
