package com.fssc.archive.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;

class ArchiveBridgeSignerTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private final ArchiveBridgeSigner signer = new ArchiveBridgeSigner(new ArchiveCryptoService("legacy"));

    @Test
    void matchesDocumentedCanonicalVector() {
        // 原文 = 1700000000.7|GET|/api/archive-bridge/ping.
        // 盐值分隔符必须是 '|'，与 FSSC ArchiveBridgeGuard.saltOf() 对齐。
        assertEquals("sha256=e0a105aa08b2ef49fbc2d2a41cf48deeb36b83fd73aba323b9b65aa32f38d1ec",
                signer.sign(SECRET, 1700000000L, 7L, "GET", "/api/archive-bridge/ping", ""));
    }

    @Test
    void queryStringIsExcludedButBodyIsSigned() {
        String withoutQuery = signer.sign(SECRET, 1700000000L, 7L, "GET",
                "/api/archive-bridge/voucher/by-no", "");
        assertEquals(withoutQuery, signer.sign(SECRET, 1700000000L, 7L, "GET",
                "/api/archive-bridge/voucher/by-no?voucherNo=V-001", ""));
        assertNotEquals(withoutQuery, signer.sign(SECRET, 1700000000L, 7L, "POST",
                "/api/archive-bridge/voucher/by-no", "{\"voucherNo\":\"V-001\"}"));
    }

    @Test
    void tenantMethodPathAndTimestampAreBound() {
        String expected = signer.sign(SECRET, 1700000000L, 7L, "GET", "/api/archive-bridge/ping", "");
        assertNotEquals(expected, signer.sign(SECRET, 1700000000L, 8L, "GET", "/api/archive-bridge/ping", ""));
        assertNotEquals(expected, signer.sign(SECRET, 1700000000L, 7L, "POST", "/api/archive-bridge/ping", ""));
        assertNotEquals(expected, signer.sign(SECRET, 1700000000L, 7L, "GET", "/api/archive-bridge/other", ""));
        assertNotEquals(expected, signer.sign(SECRET, 1700000001L, 7L, "GET", "/api/archive-bridge/ping", ""));
    }

    @Test
    void dualModeWritesSm3Signature() {
        ArchiveBridgeSigner smSigner = new ArchiveBridgeSigner(new ArchiveCryptoService("dual"));

        assertEquals("sm3=334920bf0ba27b37e46a462141fd8b16d3e79f9f678f4f6b07b559f88af93791",
                smSigner.sign(SECRET, 1700000000L, 7L, "GET", "/api/archive-bridge/ping", ""));
    }

    @Test
    void weakOrMissingSecretIsNotProductionReady() {
        assertFalse(ArchiveBridgeSigner.hasSecret(null));
        assertFalse(ArchiveBridgeSigner.hasSecret(""));
        assertFalse(ArchiveBridgeSigner.hasSecret("short"));
        assertTrue(ArchiveBridgeSigner.hasSecret(SECRET));
    }
}
