package com.fssc.archive.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;

/** 本机目录对象存储（原 ArchiveLocalFileService 落盘逻辑外移）。 */
@Component
public class LocalObjectStorage implements ArchiveObjectStorage {

    private final String configuredDir;

    public LocalObjectStorage(@Value("${archive.local-files.dir:./data/archive-files}") String configuredDir) {
        this.configuredDir = configuredDir;
    }

    @Override
    public String provider() {
        return "local";
    }

    public Path root() {
        try {
            Path root = Path.of(configuredDir).toAbsolutePath().normalize();
            Files.createDirectories(root);
            return root;
        } catch (IOException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "本机文件目录不可用，请联系管理员检查存储配置");
        }
    }

    /** 安全解析单层对象键，返回真实存在的文件路径；不存在返回 null。 */
    public Path existingPath(String objectKey) {
        if (!isSafeKey(objectKey)) {
            return null;
        }
        try {
            Path root = root().toRealPath();
            Path path = root.resolve(objectKey).normalize();
            if (!path.startsWith(root) || !Files.isRegularFile(path)) {
                return null;
            }
            Path real = path.toRealPath();
            return real.startsWith(root) ? real : null;
        } catch (IOException ex) {
            return null;
        }
    }

    @Override
    public void put(String objectKey, Path source, long size, String sha256Hex) throws IOException {
        if (!isSafeKey(objectKey)) {
            throw new IOException("非法对象键");
        }
        Path target = root().resolve(objectKey);
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public InputStream get(String objectKey) throws IOException {
        if (!isSafeKey(objectKey)) {
            throw new IOException("非法对象键");
        }
        return Files.newInputStream(root().resolve(objectKey));
    }

    @Override
    public boolean exists(String objectKey) {
        return existingPath(objectKey) != null;
    }

    @Override
    public void delete(String objectKey) throws IOException {
        if (!isSafeKey(objectKey)) {
            return;
        }
        Files.deleteIfExists(root().resolve(objectKey));
    }

    public static boolean isSafeKey(String objectKey) {
        return objectKey != null && objectKey.matches("[A-Za-z0-9._-]{1,200}")
                && !objectKey.equals(".") && !objectKey.equals("..");
    }
}
