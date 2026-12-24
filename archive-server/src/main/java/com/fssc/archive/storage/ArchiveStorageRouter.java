package com.fssc.archive.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;

import lombok.RequiredArgsConstructor;

/**
 * 对象存储路由：按 {@code archive.storage.provider} 写入，按引用前缀双读。
 *
 * <p>引用格式：本机对象为裸对象键（兼容历史数据）或 {@code local:<key>}；
 * S3 对象为 {@code s3:<key>}。读取时按前缀路由，因此切换 provider 后旧数据仍可读。</p>
 */
@Service
@RequiredArgsConstructor
public class ArchiveStorageRouter {

    public static final String S3_PREFIX = "s3:";
    public static final String LOCAL_PREFIX = "local:";

    private final LocalObjectStorage local;
    private final S3ObjectStorage s3;

    @Value("${archive.storage.provider:local}")
    private String configuredProvider;

    public String provider() {
        return configuredProvider == null ? "local" : configuredProvider.trim().toLowerCase(Locale.ROOT);
    }

    public String put(String objectKey, Path source, long size, String sha256Hex) throws IOException {
        String provider = provider();
        if ("s3".equals(provider)) {
            s3.put(objectKey, source, size, sha256Hex);
            return S3_PREFIX + objectKey;
        }
        if ("local".equals(provider)) {
            local.put(objectKey, source, size, sha256Hex);
            return objectKey;
        }
        throw new BizException(ErrorCode.SYSTEM_ERROR,
                "不支持的档案存储提供方：" + provider + "（仅支持 local/s3）");
    }

    public boolean isRemote(String ref) {
        return ref != null && ref.startsWith(S3_PREFIX);
    }

    public InputStream open(String ref) throws IOException {
        if (isRemote(ref)) {
            return s3.get(key(ref));
        }
        return local.get(key(ref));
    }

    public boolean exists(String ref) {
        try {
            if (ref == null || ref.isBlank()) {
                return false;
            }
            return isRemote(ref) ? s3.exists(key(ref)) : local.exists(key(ref));
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    public void delete(String ref) throws IOException {
        if (ref == null || ref.isBlank()) {
            return;
        }
        if (isRemote(ref)) {
            s3.delete(key(ref));
        } else {
            local.delete(key(ref));
        }
    }

    /** 本机引用返回真实文件路径；远程引用返回 null。 */
    public Path localPath(String ref) {
        if (ref == null || ref.isBlank() || isRemote(ref)) {
            return null;
        }
        return local.existingPath(key(ref));
    }

    public static String key(String ref) {
        if (ref == null) {
            return "";
        }
        if (ref.startsWith(S3_PREFIX)) {
            return ref.substring(S3_PREFIX.length());
        }
        if (ref.startsWith(LOCAL_PREFIX)) {
            return ref.substring(LOCAL_PREFIX.length());
        }
        return ref;
    }
}
