package com.fssc.archive.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ArchiveLocalFileServiceTest {

    @ParameterizedTest
    @CsvSource({
            "text/html, false",
            "application/xhtml+xml, false",
            "image/svg+xml, false",
            "application/json, false",
            "application/pdf, true",
            "image/png, true",
            "video/mp4, true",
            "text/plain, true"
    })
    void activeContentIsForcedToDownload(String detectedType, boolean inline) {
        ArchiveLocalFileService.LocalFileDownload download =
                ArchiveLocalFileService.localDownload(Path.of("file.bin"), "文件", detectedType);

        assertEquals(inline, download.inline());
        assertEquals(inline ? detectedType : "application/octet-stream", download.contentType());
    }

    @Test
    void unknownContentTypeIsForcedToDownload() {
        ArchiveLocalFileService.LocalFileDownload download =
                ArchiveLocalFileService.localDownload(Path.of("file.bin"), "文件", null);

        assertFalse(download.inline());
        assertEquals("application/octet-stream", download.contentType());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12", "local:", "local:abc", "local:-1", "local:999999999999999999999999"})
    void invalidLocalReferenceIsIgnored(String ref) {
        assertNull(ArchiveLocalFileService.localId(ref));
    }

    @Test
    void validLocalReferenceIsParsed() {
        assertEquals(123L, ArchiveLocalFileService.localId("local:123"));
        assertTrue(ArchiveLocalFileService.localId("local:123") > 0);
    }
}
