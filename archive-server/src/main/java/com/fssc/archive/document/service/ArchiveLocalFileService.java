package com.fssc.archive.document.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.ArchiveAttachment;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.ArchiveAttachmentMapper;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.framework.datasource.FsscDataSource;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArSubmission;
import com.fssc.archive.lifecycle.entity.ArSubmissionFile;
import com.fssc.archive.lifecycle.mapper.ArSubmissionFileMapper;
import com.fssc.archive.lifecycle.mapper.ArSubmissionMapper;
import com.fssc.archive.storage.ArchiveStorageRouter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@FsscDataSource("document")
public class ArchiveLocalFileService {

    private static final String LOCAL_PREFIX = "local:";
    private static final java.util.Set<String> INLINE_CONTENT_TYPES = java.util.Set.of(
            "application/pdf",
            "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp", "image/avif", "image/tiff",
            "video/mp4", "video/webm", "video/quicktime",
            "audio/mpeg", "audio/wav", "audio/ogg", "audio/mp4",
            "text/plain");

    private final ArchiveService archiveService;
    private final ArchiveAttachmentService archiveAttachmentService;
    private final ArchiveAttachmentMapper attachmentMapper;
    private final OpArchiveItemMapper itemMapper;
    private final ArchiveSearchIndexService searchIndexService;
    private final ArSubmissionMapper submissionMapper;
    private final ArSubmissionFileMapper submissionFileMapper;
    private final ObjectMapper objectMapper;
    private final ArchiveStorageRouter storage;

    @Transactional(rollbackFor = Exception.class)
    public synchronized Map<String, Object> upload(Long archiveId, Long itemId, MultipartFile file) {
        archiveService.requireEditableVolume(archiveId);
        OpArchiveItem item = itemId == null ? null : archiveService.listVolumeItems(archiveId).stream()
                .filter(row -> itemId.equals(row.getId()))
                .findFirst()
                .orElse(null);
        if (item == null || !"MANUAL".equals(item.getBillType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该件不属于本案卷的手动登记目录，未上传文件");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择要上传的文件");
        }
        StoredFile storedFile = storeFile(file);
        try {
            // 同卷同件内容去重：同一哈希重复上传直接拒收，避免同件出现两条一样的文件
            List<ArchiveAttachment> sameContent = attachmentMapper.selectList(
                    new LambdaQueryWrapper<ArchiveAttachment>()
                            .eq(ArchiveAttachment::getArchiveId, archiveId)
                            .eq(ArchiveAttachment::getItemId, itemId)
                            .eq(ArchiveAttachment::getContentHash, storedFile.hash()));
            if (!sameContent.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "本件已存在内容相同的文件「" + sameContent.get(0).getFileName() + "」，未重复保存");
            }
            // 附件归属写 item_id（件级），file_ids 由服务层同步为冗余投影；
            // 件内顺序与角色按 DA/T 94—2022 16.1 c) 的口径自动落位。
            Long attachmentId = archiveAttachmentService.addAttachment(
                    archiveId, itemId,
                    storedFile.extension().replace(".", "").toUpperCase(),
                    storedFile.fileName(), storedFile.ref(), file.getSize(), storedFile.hash(),
                    null);
            ArchiveAttachment attachment = archiveAttachmentService.getById(attachmentId);
            String fileRef = LOCAL_PREFIX + attachmentId;
            log.info("手动档案 {} 件 {} 上传文件 {}（{} 字节，角色 {}）",
                    archiveId, itemId, storedFile.fileName(), file.getSize(), attachment.getDocRole());
            return fileRow(fileRef, attachment, item.getSeqNo());
        } catch (RuntimeException ex) {
            deleteStoredQuietly(storedFile.ref());
            throw ex;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long archiveId, Long fileId) {
        archiveService.requireEditableVolume(archiveId);
        String ref = LOCAL_PREFIX + fileId;
        ArchiveAttachment attachment = attachmentMapper.selectById(fileId);
        if (attachment == null || !archiveId.equals(attachment.getArchiveId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件记录不存在或已失效");
        }
        // 归属以 item_id 为准；仅有历史数据（改造前上传）没有 item_id 时才回退扫描 file_ids
        OpArchiveItem owner = null;
        if (attachment.getItemId() != null) {
            owner = archiveService.listVolumeItems(archiveId).stream()
                    .filter(row -> attachment.getItemId().equals(row.getId()))
                    .findFirst().orElse(null);
        } else {
            for (OpArchiveItem item : archiveService.listVolumeItems(archiveId)) {
                if (splitRefs(item.getFileIds()).contains(ref)) {
                    owner = item;
                    break;
                }
            }
        }
        if (owner == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "该文件不在本案卷的卷内清单里，无权删除");
        }
        // 行删除与 file_ids 投影清理由附件服务单点完成，避免两处各写一套谓词
        archiveAttachmentService.deleteAttachment(fileId);
        deleteStoredQuietly(attachment.getFileUrl());
        log.info("手动档案 {} 件 {} 删除文件 {}（{}）", archiveId, owner.getId(), fileId, attachment.getFileName());
    }

    /**
     * 提交单上传附件：仅待整理阶段可增删，转卷后只读。
     */
    @Transactional(rollbackFor = Exception.class)
    public synchronized Map<String, Object> uploadSubmission(Long submissionId, MultipartFile file) {
        requireEditableSubmission(submissionId);
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择要上传的文件");
        }
        StoredFile storedFile = storeFile(file);
        try {
            ArSubmissionFile row = new ArSubmissionFile();
            row.setSubmissionId(submissionId);
            row.setFileName(storedFile.fileName());
            row.setStoredName(storedFile.ref());
            row.setFileSize(file.getSize());
            row.setContentHash(storedFile.hash());
            row.setCreatedBy(UserContext.get() == null ? null : UserContext.get().getUserId());
            row.setCreatedAt(LocalDateTime.now());
            submissionFileMapper.insert(row);
            log.info("提交单 {} 上传附件 {}（{} 字节）", submissionId, storedFile.fileName(), file.getSize());
            return submissionFileRow(row);
        } catch (RuntimeException ex) {
            deleteStoredQuietly(storedFile.ref());
            throw ex;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void importSubmissionFiles(Long archiveId, Long itemId, Long submissionId) {
        ArSubmission submission = submissionMapper.selectById(submissionId);
        if (submission == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        }
        Set<String> refs = new java.util.LinkedHashSet<>(splitRefs(
                archiveService.listVolumeItems(archiveId).stream()
                        .filter(row -> row.getId().equals(itemId)).findFirst().map(OpArchiveItem::getFileIds).orElse(null)));
        Set<String> storedNames = archiveAttachmentService.listByArchive(archiveId).stream()
                .map(ArchiveAttachment::getFileUrl).collect(java.util.stream.Collectors.toSet());
        for (ArSubmissionFile file : submissionFileMapper.selectList(new LambdaQueryWrapper<ArSubmissionFile>()
                .eq(ArSubmissionFile::getSubmissionId, submissionId).orderByAsc(ArSubmissionFile::getId))) {
            if (storedNames.contains(file.getStoredName())) {
                continue;
            }
            Long attachmentId = archiveAttachmentService.addAttachment(archiveId, itemId,
                    extension(file.getFileName()).replace(".", "").toUpperCase(), file.getFileName(),
                    file.getStoredName(), file.getFileSize(), file.getContentHash(), "OTHER");
            refs.add(LOCAL_PREFIX + attachmentId);
        }
        if (submission.getFileManifest() != null && !submission.getFileManifest().isBlank()) {
            try {
                List<Map<String, Object>> manifest = objectMapper.readValue(submission.getFileManifest(),
                        new TypeReference<List<Map<String, Object>>>() { });
                for (Map<String, Object> file : manifest) {
                    Object fileId = file.get("fileId");
                    if (fileId != null && String.valueOf(fileId).matches("\\d+")) {
                        refs.add(String.valueOf(fileId));
                    }
                }
            } catch (IOException error) {
                throw new BizException(ErrorCode.PARAM_INVALID, "提交单文件清单不是合法 JSON");
            }
        }
        OpArchiveItem update = new OpArchiveItem();
        update.setId(itemId);
        update.setFileIds(refs.isEmpty() ? null : String.join(",", refs));
        update.setUpdateTime(LocalDateTime.now());
        itemMapper.updateById(update);
        searchIndexService.indexItem(itemMapper.selectById(itemId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void importText(Long archiveId, Long itemId, String fileName, String content) {
        if (content == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "电子凭证原文为空");
        }
        byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String safeName = safeFileName(fileName);
        String suffix = extension(safeName);
        Path temp = null;
        String ref = null;
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            temp = Files.createTempFile("archive-text-", ".tmp");
            Files.write(temp, bytes);
            ref = storage.put(UUID.randomUUID() + suffix, temp, bytes.length, hash);
            archiveAttachmentService.addAttachment(archiveId, itemId,
                    suffix.replace(".", "").toUpperCase(), safeName, ref,
                    (long) bytes.length, hash, "VOUCHER");
        } catch (IOException error) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "电子凭证原文保存失败");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        } catch (RuntimeException error) {
            if (ref != null) {
                deleteStoredQuietly(ref);
            }
            throw error;
        } finally {
            if (temp != null) {
                deleteQuietly(temp);
            }
        }
    }

    public List<Map<String, Object>> listSubmissionFiles(Long submissionId) {
        if (submissionMapper.selectById(submissionId) == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        }
        return submissionFileMapper.selectList(new LambdaQueryWrapper<ArSubmissionFile>()
                        .eq(ArSubmissionFile::getSubmissionId, submissionId)
                        .orderByAsc(ArSubmissionFile::getId))
                .stream().map(ArchiveLocalFileService::submissionFileRow).toList();
    }

    public LocalFileDownload resolveSubmissionDownload(Long submissionId, Long fileId) {
        ArSubmissionFile row = submissionFileMapper.selectById(fileId);
        if (row == null || !submissionId.equals(row.getSubmissionId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "附件记录不存在或已失效");
        }
        return resolveStoredRef(row.getStoredName(), row.getFileName());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSubmissionFile(Long submissionId, Long fileId) {
        requireEditableSubmission(submissionId);
        ArSubmissionFile row = submissionFileMapper.selectById(fileId);
        if (row == null || !submissionId.equals(row.getSubmissionId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "附件记录不存在或已失效");
        }
        submissionFileMapper.deleteById(fileId);
        deleteStoredQuietly(row.getStoredName());
        log.info("提交单 {} 删除附件 {}（{}）", submissionId, fileId, row.getFileName());
    }

    private ArSubmission requireEditableSubmission(Long submissionId) {
        ArSubmission submission = submissionMapper.selectById(submissionId);
        if (submission == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单不存在：" + submissionId);
        }
        if (!"RECEIVED".equals(submission.getStatus()) && !"CHECKED".equals(submission.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "提交单已流转，附件不可再修改");
        }
        return submission;
    }

    public List<Map<String, Object>> listLocalFiles(Long archiveId) {
        List<OpArchiveItem> items = archiveService.listVolumeItems(archiveId);
        if (items.isEmpty()) {
            return List.of();
        }
        // 件号 → 件ID，用于把附件行映射回卷内位置
        Map<Long, Integer> seqByItem = new LinkedHashMap<>();
        Map<Long, Long> itemIdByLegacyRef = new LinkedHashMap<>();
        for (OpArchiveItem item : items) {
            seqByItem.put(item.getId(), item.getSeqNo());
            for (String ref : splitRefs(item.getFileIds())) {
                Long id = localId(ref);
                if (id != null) {
                    itemIdByLegacyRef.put(id, item.getId());
                }
            }
        }
        List<ArchiveAttachment> rows = archiveAttachmentService.listByArchive(archiveId).stream()
                .filter(row -> "ITEM".equals(row.getAttachLevel()) || row.getItemId() != null)
                .toList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (ArchiveAttachment attachment : rows) {
            // 改造前的历史行没有 item_id，用 file_ids 投影兜底定位件号
            Long itemId = attachment.getItemId() != null
                    ? attachment.getItemId() : itemIdByLegacyRef.get(attachment.getId());
            if (itemId == null) {
                continue;
            }
            out.add(fileRow(LOCAL_PREFIX + attachment.getId(), attachment, seqByItem.get(itemId)));
        }
        return out;
    }



    public LocalFileDownload resolveDownload(Long archiveId, Long fileId) {
        String ref = LOCAL_PREFIX + fileId;
        if (!ownsLocalFile(archiveId, ref)) {
            throw new BizException(ErrorCode.FORBIDDEN, "该文件不在本案卷的卷内清单里，无权调取");
        }
        ArchiveAttachment attachment = attachmentMapper.selectById(fileId);
        if (attachment == null || !archiveId.equals(attachment.getArchiveId())
                || attachment.getFileUrl() == null || attachment.getFileUrl().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件记录不存在或已失效");
        }
        return resolveStoredRef(attachment.getFileUrl(), attachment.getFileName());
    }

    /** 按附件 ID 取本地文件名（凭证穿透元数据回填用）；非本地件返回 null。 */
    public String localFileName(Long fileId) {
        if (fileId == null) {
            return null;
        }
        ArchiveAttachment a = attachmentMapper.selectById(fileId);
        return a == null ? null : a.getFileName();
    }

    /**
     * 按附件 ID 直接解析本地文件（取证包入包用，不限定归属卷）。
     * 只认本系统上传件（archive_attachment 表）；会计系统来源件返回 null 走契约层。
     */
    public LocalFileDownload resolveAnyLocalDownload(Long fileId) {
        if (fileId == null) {
            return null;
        }
        ArchiveAttachment attachment = attachmentMapper.selectById(fileId);
        if (attachment == null || attachment.getFileUrl() == null || attachment.getFileUrl().isBlank()) {
            return null;
        }
        try {
            return resolveStoredRef(attachment.getFileUrl(), attachment.getFileName());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public boolean ownsLocalFile(Long archiveId, String fileRef) {
        if (fileRef == null || !fileRef.startsWith(LOCAL_PREFIX)) {
            return false;
        }
        for (OpArchiveItem item : archiveService.listVolumeItems(archiveId)) {
            for (String ref : splitRefs(item.getFileIds())) {
                if (fileRef.equals(ref)) {
                    return true;
                }
            }
        }
        return false;
    }

    static LocalFileDownload localDownload(Path path, String fileName, String detectedType) {
        String contentType = detectedType == null ? "application/octet-stream"
                : detectedType.toLowerCase(java.util.Locale.ROOT);
        boolean inline = INLINE_CONTENT_TYPES.contains(contentType);
        return new LocalFileDownload(path, null, fileName,
                inline ? contentType : "application/octet-stream", inline);
    }

    static Long localId(String ref) {
        if (ref == null || !ref.startsWith(LOCAL_PREFIX)) {
            return null;
        }
        String value = ref.substring(LOCAL_PREFIX.length());
        if (!value.matches("\\d+")) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Map<String, Object> fileRow(String ref, ArchiveAttachment attachment, Integer seqNo) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("fileId", ref);
        row.put("fileName", attachment.getFileName());
        row.put("fileSize", attachment.getFileSize());
        row.put("fileMd5", attachment.getContentHash());
        row.put("contentHash", attachment.getContentHash());
        row.put("pageFrom", attachment.getPageFrom());
        row.put("pageCount", attachment.getPageCount());
        row.put("seqNo", seqNo);
        // 件级归属：卷内目录逐件展开时按 itemId 归组，不再靠 seqNo 反推
        row.put("itemId", attachment.getItemId());
        row.put("attachLevel", attachment.getAttachLevel());
        row.put("docRole", attachment.getDocRole());
        row.put("sortNo", attachment.getSortNo());
        row.put("source", "本系统上传");
        return row;
    }

    private static Map<String, Object> submissionFileRow(ArSubmissionFile row) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("fileId", row.getId());
        data.put("fileName", row.getFileName());
        data.put("fileSize", row.getFileSize());
        data.put("contentHash", row.getContentHash());
        data.put("createdAt", row.getCreatedAt());
        data.put("source", "收集托盘上传");
        return data;
    }

    private StoredFile storeFile(MultipartFile file) {
        String fileName = safeFileName(file.getOriginalFilename());
        String extension = extension(fileName);
        Path temp = null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            temp = Files.createTempFile("archive-upload-", ".tmp");
            try (InputStream input = new DigestInputStream(file.getInputStream(), digest);
                 OutputStream output = Files.newOutputStream(temp)) {
                input.transferTo(output);
            }
            String hash = HexFormat.of().formatHex(digest.digest());
            String ref = storage.put(UUID.randomUUID() + extension, temp, Files.size(temp), hash);
            return new StoredFile(ref, fileName, extension, hash);
        } catch (IOException | NoSuchAlgorithmException ex) {
            log.warn("文件保存失败: {}", ex.getMessage());
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件保存失败，请稍后重试");
        } finally {
            if (temp != null) {
                deleteQuietly(temp);
            }
        }
    }

    private record StoredFile(String ref, String fileName, String extension, String hash) {
    }

    /**
     * 按存储引用解析下载：远端 {@code s3:} 走对象存储流；本机裸文件名 / {@code local:} 走本地目录。
     * 两种引用都只允许单层对象键，杜绝路径穿越。
     */
    private LocalFileDownload resolveStoredRef(String ref, String fileName) {
        if (ref == null || ref.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件记录不存在或已失效");
        }
        if (storage.isRemote(ref)) {
            if (!storage.exists(ref)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "文件内容不存在或已失效");
            }
            String detected = java.net.URLConnection.guessContentTypeFromName(fileName == null ? "" : fileName);
            String contentType = detected == null ? "application/octet-stream"
                    : detected.toLowerCase(java.util.Locale.ROOT);
            boolean inline = INLINE_CONTENT_TYPES.contains(contentType);
            return new LocalFileDownload(null, () -> storage.open(ref), fileName,
                    inline ? contentType : "application/octet-stream", inline);
        }
        Path real = storage.localPath(ref);
        if (real == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件内容不存在或已失效");
        }
        try {
            return localDownload(real, fileName, Files.probeContentType(real));
        } catch (IOException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件内容不存在或已失效");
        }
    }

    private static List<String> splitRefs(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    private static String safeFileName(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        return name.isEmpty() || name.length() > 180 ? "未命名文件" : name;
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return ".bin";
        }
        String value = fileName.substring(dot + 1).toLowerCase().replaceAll("[^a-z0-9]", "");
        return value.length() > 10 || value.isEmpty() ? ".bin" : "." + value;
    }

    private void deleteStoredQuietly(String ref) {
        if (ref == null || ref.isBlank()) {
            return;
        }
        try {
            storage.delete(ref);
        } catch (IOException | RuntimeException ex) {
            log.warn("物理文件清理失败: {}（{}）", ref, ex.getMessage());
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            log.warn("临时文件清理失败: {}", path);
        }
    }

    /**
     * 下载记录：本机对象带真实路径；对象存储对象带懒加载流源。调用方统一用 {@link #resource()} 取流。
     */
    public record LocalFileDownload(Path path, InputStreamSource source, String fileName,
                                     String contentType, boolean inline) {

        public Resource resource() {
            if (path != null) {
                return new FileSystemResource(path);
            }
            if (source == null) {
                throw new IllegalStateException("文件下载源缺失");
            }
            try {
                return new InputStreamResource(source.getInputStream());
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException("读取文件内容失败", ex);
            }
        }

        public byte[] bytes() {
            try (InputStream in = resource().getInputStream()) {
                return in.readAllBytes();
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException("读取文件内容失败", ex);
            }
        }
    }
}
