package com.fssc.archive.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;

class OpenApiSignerTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final String TS = "1700000000";

    @Test
    void dualModeMatchesFixedSm3Vector() {
        OpenApiSigner signer = new OpenApiSigner(new ArchiveCryptoService("dual"));

        assertEquals("sm3=5e13a2d6b022224ac845659e95dd99f6aa6eaad45e00e2eb3cce40b1d953d882",
                signer.sign(SECRET, TS, "7", "V-001"));
    }

    @Test
    void dualVerifiesLegacySmAndUnprefixedSignatures() {
        OpenApiSigner legacy = new OpenApiSigner(new ArchiveCryptoService("legacy"));
        OpenApiSigner dual = new OpenApiSigner(new ArchiveCryptoService("dual"));
        String oldSignature = legacy.sign(SECRET, TS, "7", "V-001");
        String newSignature = dual.sign(SECRET, TS, "7", "V-001");

        assertNull(verify(dual, oldSignature));
        assertNull(verify(dual, newSignature));
        assertNull(verify(dual, oldSignature.substring(7)));
        assertNull(verify(dual, newSignature.substring(4)));
    }

    @Test
    void smModeRejectsLegacyAndTamperedVoucher() {
        OpenApiSigner legacy = new OpenApiSigner(new ArchiveCryptoService("legacy"));
        OpenApiSigner sm = new OpenApiSigner(new ArchiveCryptoService("sm"));

        assertEquals("invalid " + OpenApiSigner.P_SIGN,
                sm.verify(SECRET, TS, legacy.sign(SECRET, TS, "7", "V-001"), "7", "V-001", 1700000000L, 300));
        assertEquals("invalid " + OpenApiSigner.P_SIGN,
                sm.verify(SECRET, TS, sm.sign(SECRET, TS, "7", "V-001"), "7", "V-002", 1700000000L, 300));
    }

    private static String verify(OpenApiSigner signer, String signature) {
        return signer.verify(SECRET, TS, signature, "7", "V-001", 1700000000L, 300);
    }
}
