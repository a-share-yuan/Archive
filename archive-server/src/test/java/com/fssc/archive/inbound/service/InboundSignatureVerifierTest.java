package com.fssc.archive.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;

class InboundSignatureVerifierTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final long TS = 1700000000L;
    private static final String BODY = "{\"x\":1}";

    @Test
    void legacyAndSmModesMatchFixedVectors() {
        InboundSignatureVerifier legacy = new InboundSignatureVerifier(new ArchiveCryptoService("legacy"));
        InboundSignatureVerifier sm = new InboundSignatureVerifier(new ArchiveCryptoService("dual"));

        assertEquals("sha256=f96815cde1e87f7ae6bb3219468d300693b37e3af60ff64195993b6c1ab48355",
                legacy.sign(SECRET, TS, "CH1", "POST", "/api/inbound/standard-voucher", BODY));
        assertEquals("sm3=9d1f7aace74a4f4f045113cc4e5531015b5058783b4d6385fc3f066a044b1d74",
                sm.sign(SECRET, TS, "CH1", "POST", "/api/inbound/standard-voucher", BODY));
    }

    @Test
    void dualVerifiesLegacySmAndUnprefixedSignatures() {
        InboundSignatureVerifier legacy = new InboundSignatureVerifier(new ArchiveCryptoService("legacy"));
        InboundSignatureVerifier dual = new InboundSignatureVerifier(new ArchiveCryptoService("dual"));
        String oldSignature = legacy.sign(SECRET, TS, "CH1", "POST", "/api/inbound/standard-voucher", BODY);
        String newSignature = dual.sign(SECRET, TS, "CH1", "POST", "/api/inbound/standard-voucher", BODY);

        assertNull(verify(dual, oldSignature, BODY));
        assertNull(verify(dual, newSignature, BODY));
        assertNull(verify(dual, oldSignature.substring(7), BODY));
        assertNull(verify(dual, newSignature.substring(4), BODY));
    }

    @Test
    void smModeRejectsLegacyAndTamperedPayload() {
        InboundSignatureVerifier legacy = new InboundSignatureVerifier(new ArchiveCryptoService("legacy"));
        InboundSignatureVerifier sm = new InboundSignatureVerifier(new ArchiveCryptoService("sm"));
        String oldSignature = legacy.sign(SECRET, TS, "CH1", "POST", "/api/inbound/standard-voucher", BODY);

        assertEquals("invalid " + InboundSignatureVerifier.H_SIGNATURE, verify(sm, oldSignature, BODY));
        assertEquals("invalid " + InboundSignatureVerifier.H_SIGNATURE,
                verify(sm, sm.sign(SECRET, TS, "CH1", "POST", "/api/inbound/standard-voucher", BODY),
                        "{\"x\":2}"));
    }

    private static String verify(InboundSignatureVerifier verifier, String signature, String body) {
        return verifier.verify(SECRET, Long.toString(TS), signature, "CH1", "POST",
                "/api/inbound/standard-voucher?ignored=1", body, TS, 300);
    }
}
