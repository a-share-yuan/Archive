package com.fssc.archive.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalObjectStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void putGetExistsDeleteRoundTrip() throws Exception {
        LocalObjectStorage storage = new LocalObjectStorage(tempDir.toString());
        Path source = Files.createTempFile("upload-", ".txt");
        Files.writeString(source, "hello");
        storage.put("obj-1.txt", source, 5, "hash");

        assertTrue(storage.exists("obj-1.txt"));
        try (var in = storage.get("obj-1.txt")) {
            assertEquals("hello", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        storage.delete("obj-1.txt");
        assertFalse(storage.exists("obj-1.txt"));
    }

    @Test
    void rejectsTraversalAndIllegalKeys() {
        LocalObjectStorage storage = new LocalObjectStorage(tempDir.toString());
        assertFalse(storage.exists("../escape.txt"));
        assertFalse(storage.exists("a/b.txt"));
        assertFalse(storage.exists(""));
        assertThrows(IOException.class, () -> storage.get("../escape.txt"));
    }
}
