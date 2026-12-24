package com.fssc.archive.trust;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.integration.AccountingSystemPort;
import com.fssc.archive.integration.model.SysFile;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class ArchiveSignatureService {

    public static final String PASS = SignatureCheck.PASS;
    public static final String WARN = SignatureCheck.WARN;
    public static final String FAIL = SignatureCheck.FAIL;
    public static final String DISABLED = "DISABLED";

    private static final long MAX_FILE_SIZE = 64L * 1024 * 1024;

    private final ArchiveTrustProperties properties;
    private final TrustStoreService trustStore;
    private final PdfSignatureVerifier pdfVerifier;
    private final OfdSignatureVerifier ofdVerifier;
    private final AccountingSystemPort accounting;

    @Value("${archive.local-files.dir:./data/archive-files}")
    private String localFilesDir;

    public SignatureResult verify(OpArchive archive, List<ArchiveAttachment> attachments) {
        if (!properties.isEnabled()) {
            return new SignatureResult(DISABLED, "电子验签未启用");
        }
        List<String> notes = new ArrayList<>();
        List<SignatureCheck> checks = new ArrayList<>();
        for (ArchiveAttachment attachment : attachments) {
            String extension = extension(attachment.getFileName());
            if (!"pdf".equals(extension) && !"ofd".equals(extension)) {
                continue;
            }
            try {
                Path root = Path.of(localFilesDir).toAbsolutePath().normalize();
                Path stored = Path.of(attachment.getFileUrl());
                if (stored.isAbsolute() || stored.getNameCount() != 1 || stored.getFileName() == null) {
                    throw new IOException("附件存储路径不合法");
                }
                Path path = root.resolve(stored).normalize();
                if (!path.startsWith(root) || !Files.isRegularFile(path) || Files.size(path) > MAX_FILE_SIZE) {
                    throw new IOException("附件不存在或超出验签大小限制");
                }
                checks.add(verifyFile(attachment.getFileName(), Files.readAllBytes(path)));
            } catch (Exception ex) {
                checks.add(new SignatureCheck(SignatureCheck.WARN,
                        attachment.getFileName() + " 无法读取：" + ex.getClass().getSimpleName()));
            }
        }
        checks.addAll(verifyRemoteFiles(archive));
        if (checks.isEmpty()) {
            return new SignatureResult(WARN, "未发现可验签的 PDF/OFD 载体");
        }
        boolean failed = false;
        boolean warned = false;
        for (int i = 0; i < checks.size(); i++) {
            SignatureCheck check = checks.get(i);
            notes.add(check.message());
            failed |= SignatureCheck.FAIL.equals(check.status());
            warned |= !SignatureCheck.PASS.equals(check.status());
        }
        String status = failed ? FAIL : warned ? WARN : PASS;
        return new SignatureResult(status, String.join("；", notes));
    }

    private List<SignatureCheck> verifyRemoteFiles(OpArchive archive) {
        Set<Long> ids = new LinkedHashSet<>();
        if (archive.getFileId() != null) {
            ids.add(archive.getFileId());
        }
        for (Long id : parseIds(archive.getRelatedIds())) {
            ids.add(id);
        }
        if (ids.isEmpty()) {
            return List.of();
        }
        try {
            List<SysFile> files = accounting.listFiles(TenantContext.getTenantId(), ids.stream().toList());
            List<SignatureCheck> checks = new ArrayList<>();
            for (SysFile file : files) {
                String extension = extension(file.getFileName());
                if (!"pdf".equals(extension) && !"ofd".equals(extension)) {
                    continue;
                }
                AccountingSystemPort.FileBytes bytes = accounting.downloadFile(
                        TenantContext.getTenantId(), file.getId());
                if (bytes == null || bytes.content() == null || bytes.content().length > MAX_FILE_SIZE) {
                    checks.add(new SignatureCheck(SignatureCheck.WARN,
                            (file.getFileName() == null ? file.getId() : file.getFileName()) + " 无法下载或超出验签大小限制"));
                } else {
                    checks.add(verifyFile(file.getFileName(), bytes.content()));
                }
            }
            return checks;
        } catch (Exception ex) {
            log.warn("远端 PDF/OFD 验签取件失败，保持 WARN: {}", ex.getClass().getSimpleName());
            return List.of(new SignatureCheck(SignatureCheck.WARN, "远端验签取件失败"));
        }
    }

    private SignatureCheck verifyFile(String fileName, byte[] bytes) {
        String extension = extension(fileName);
        SignatureCheck check = "pdf".equals(extension)
                ? pdfVerifier.verify(bytes, trustStore)
                : ofdVerifier.verify(bytes, trustStore);
        return new SignatureCheck(check.status(), fileName + "：" + check.message());
    }

    private static List<Long> parseIds(String raw) {
        List<Long> ids = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        for (String part : raw.replaceAll("[\\[\\]\"\\s]", "").split("[,;]")) {
            if (part.matches("\\d+")) {
                try {
                    ids.add(Long.valueOf(part));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return ids;
    }

    private static String extension(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public record SignatureResult(String status, String message) {
    }
}
