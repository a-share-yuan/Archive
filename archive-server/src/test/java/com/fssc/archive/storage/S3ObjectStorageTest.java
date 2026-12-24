package com.fssc.archive.storage;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.fssc.archive.common.exception.BizException;

class S3ObjectStorageTest {

    @Test
    void unconfiguredStorageFailsClosed() {
        S3ObjectStorage storage = new S3ObjectStorage("", "", "us-east-1", "", "", true);
        assertThrows(BizException.class, () -> storage.exists("obj.bin"));
        assertThrows(BizException.class, () -> storage.get("obj.bin"));
    }
}
