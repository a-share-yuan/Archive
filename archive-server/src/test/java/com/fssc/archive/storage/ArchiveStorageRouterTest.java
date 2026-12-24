package com.fssc.archive.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchiveStorageRouterTest {

    @TempDir
    Path tempDir;

    private static void setProvider(ArchiveStorageRouter router, String provider) throws Exception {
        Field field = ArchiveStorageRouter.class.getDeclaredField("configuredProvider");
        field.setAccessible(true);
        field.set(router, provider);
    }

    @Test
    void localProviderWritesBareKeyAndKeepsLegacyReadable() throws Exception {
        LocalObjectStorage local = new LocalObjectStorage(tempDir.toString());
        S3ObjectStorage s3 = mock(S3ObjectStorage.class);
        ArchiveStorageRouter router = new ArchiveStorageRouter(local, s3);
        setProvider(router, "local");
        Path source = Files.createTempFile("up-", ".txt");
        Files.writeString(source, "abc");

        String ref = router.put("abc.txt", source, 3, "hash");
        assertEquals("abc.txt", ref);
        assertEquals(local.root().resolve("abc.txt"), router.localPath(ref));
        try (var in = router.open(ref)) {
            assertArrayEquals("abc".getBytes(), in.readAllBytes());
        }
    }

    @Test
    void s3ProviderWritesPrefixedKeyAndRoutesReadsDeletes() throws Exception {
        LocalObjectStorage local = new LocalObjectStorage(tempDir.toString());
        S3ObjectStorage s3 = mock(S3ObjectStorage.class);
        ArchiveStorageRouter router = new ArchiveStorageRouter(local, s3);
        setProvider(router, "s3");
        Path source = Files.createTempFile("up-", ".txt");
        Files.writeString(source, "abc");
        doNothing().when(s3).put(anyString(), any(Path.class), anyLong(), anyString());
        when(s3.exists("far.txt")).thenReturn(true);
        when(s3.get("far.txt")).thenReturn(new ByteArrayInputStream("remote".getBytes()));

        String ref = router.put("far.txt", source, 3, "hash");
        assertEquals("s3:far.txt", ref);
        assertNull(router.localPath(ref));
        try (var in = router.open(ref)) {
            assertArrayEquals("remote".getBytes(), in.readAllBytes());
        }
        router.delete(ref);
        verify(s3).delete("far.txt");
    }
}
