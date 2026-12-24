package com.fssc.archive.framework.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ArchiveCryptoServiceTest {

    private static final String SECRET = "archive-label-unit-test-secret-32bytes!!";
    private static final String SHA256 = "5f53b7648d24d47ea37796f471539e5b1c56753cbacb7623b45600e99f992fd3";
    private static final String SM3 = "094dca5182acde3abad176bcfc983557e868b8f04a0a3c6e17ec2641c85a8c80";

    @Test
    void sm3MatchesStandardVector() {
        assertEquals("66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0",
                new ArchiveCryptoService("sm").digestHex("SM3", "abc".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    void dualAcceptsPrefixedAndUnprefixedLegacyAndSmSignatures() {
        ArchiveCryptoService crypto = new ArchiveCryptoService("dual");

        assertTrue(crypto.verifyHmac(SECRET, "abc", "sha256=" + SHA256));
        assertTrue(crypto.verifyHmac(SECRET, "abc", SHA256));
        assertTrue(crypto.verifyHmac(SECRET, "abc", "sm3=" + SM3));
        assertTrue(crypto.verifyHmac(SECRET, "abc", SM3));
        assertFalse(crypto.verifyHmac(SECRET, "changed", "sm3=" + SM3));
    }

    @Test
    void legacyAndSmModesRejectTheOtherAlgorithm() {
        ArchiveCryptoService legacy = new ArchiveCryptoService("legacy");
        ArchiveCryptoService sm = new ArchiveCryptoService("sm");

        assertTrue(legacy.verifyHmac(SECRET, "abc", "sha256=" + SHA256));
        assertFalse(legacy.verifyHmac(SECRET, "abc", "sm3=" + SM3));
        assertTrue(sm.verifyHmac(SECRET, "abc", "sm3=" + SM3));
        assertFalse(sm.verifyHmac(SECRET, "abc", "sha256=" + SHA256));
    }

    @Test
    void currentSignatureFollowsMode() {
        ArchiveCryptoService legacy = new ArchiveCryptoService("legacy");
        ArchiveCryptoService dual = new ArchiveCryptoService("dual");

        assertEquals("sha256=" + legacy.currentHmacHex(SECRET, "abc"), legacy.currentSignaturePrefix() + SHA256);
        assertEquals("sm3=" + dual.currentHmacHex(SECRET, "abc"), dual.currentSignaturePrefix() + SM3);
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                legacy.currentBodyDigestHex("abc"));
        assertEquals("66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0",
                dual.currentBodyDigestHex("abc"));
    }

    @Test
    void explicitAlgorithmVerificationHonorsMode() {
        ArchiveCryptoService dual = new ArchiveCryptoService("dual");

        assertTrue(dual.verifyHmac("SHA256", SECRET, "abc", SHA256));
        assertTrue(dual.verifyHmac("SM3", SECRET, "abc", SM3));
        assertFalse(dual.verifyHmac("MD5", SECRET, "abc", SHA256));
    }

    @Test
    void rejectsUnknownMode() {
        assertThrows(IllegalArgumentException.class, () -> new ArchiveCryptoService("unknown"));
    }
}
