package com.fssc.archive.trust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TimestampServiceTest {

    @TempDir
    Path tempDir;

    private ArchiveTrustProperties properties;
    private TrustStoreService trustStore;
    private TimestampService service;
    private TestCryptoFixtures.RootAndLeaf keys;

    @BeforeEach
    void setUp() throws Exception {
        keys = TestCryptoFixtures.createRootAndLeaf(true);
        properties = new ArchiveTrustProperties();
        Path root = tempDir.resolve("root.pem");
        Files.writeString(root, TestCryptoFixtures.pem(keys.root().certificate()), StandardCharsets.US_ASCII);
        properties.setTrustedCaCert(root.toString());
        trustStore = new TrustStoreService(properties);
        trustStore.reload();
        service = new TimestampService(properties, trustStore);
    }

    @Test
    void validResponseReturnsVerifiedTokenSerialAndIssueTime() throws Exception {
        BigInteger nonce = new BigInteger("123456789");
        BigInteger serial = new BigInteger("987654321");
        Date issuedAt = Date.from(Instant.parse("2026-11-27T03:04:05Z"));
        byte[] response = TestCryptoFixtures.timestampResponse(keys, nonce, serial, issuedAt);

        TimestampService.TimestampResult result = service.verifyResponse(request(nonce), response);

        assertEquals(TimestampService.VERIFIED, result.status());
        assertEquals(serial.toString(), result.serialNumber());
        assertEquals(LocalDateTime.ofInstant(issuedAt.toInstant().truncatedTo(ChronoUnit.SECONDS),
                ZoneId.systemDefault()), result.issuedAt());
        assertSame(response, result.token());
        assertNotNull(result.message());
    }

    @Test
    void mismatchedNonceIsRejected() throws Exception {
        BigInteger nonce = new BigInteger("123456789");
        byte[] response = TestCryptoFixtures.timestampResponse(keys, nonce, BigInteger.ONE,
                Date.from(Instant.now()));

        TimestampService.TimestampResult result = service.verifyResponse(
                request(new BigInteger("123456788")), response);

        assertEquals(TimestampService.UNTRUSTED, result.status());
        assertNull(result.token());
    }

    @Test
    void tamperedResponseIsRejected() throws Exception {
        BigInteger nonce = new BigInteger("123456789");
        byte[] response = TestCryptoFixtures.timestampResponse(keys, nonce, BigInteger.ONE,
                Date.from(Instant.now()));
        response[response.length - 1] ^= 1;

        TimestampService.TimestampResult result = service.verifyResponse(request(nonce), response);

        assertEquals(false, TimestampService.VERIFIED.equals(result.status()));
        assertNull(result.serialNumber());
        assertNull(result.token());
    }

    @Test
    void validCryptoWithoutTrustedCaStaysUntrusted() throws Exception {
        properties.setTrustedCaCert("");
        trustStore.reload();
        BigInteger nonce = new BigInteger("123456789");
        byte[] response = TestCryptoFixtures.timestampResponse(keys, nonce, BigInteger.ONE,
                Date.from(Instant.now()));

        TimestampService.TimestampResult result = service.verifyResponse(request(nonce), response);

        assertEquals(TimestampService.UNTRUSTED, result.status());
    }

    @Test
    void missingTsaIsExplicitAndDisabledIsExplicit() {
        assertEquals(TimestampService.NOT_CONFIGURED, service.timestamp("archive-hash").status());
        properties.setEnabled(false);
        assertEquals(TimestampService.DISABLED, service.timestamp("archive-hash").status());
    }

    @Test
    void unavailableTsaFailsSoftWithNoToken() {
        properties.setTsaUrl("http://127.0.0.1:1/tsa");
        properties.setConnectTimeoutSeconds(1);
        properties.setReadTimeoutSeconds(1);
        service = new TimestampService(properties, trustStore);

        TimestampService.TimestampResult result = service.timestamp("archive-hash");

        assertEquals(TimestampService.UNAVAILABLE, result.status());
        assertNull(result.token());
        assertNotNull(result.message());
    }

    private static TimeStampRequest request(BigInteger nonce) throws Exception {
        TimeStampRequestGenerator generator = new TimeStampRequestGenerator(
                new org.bouncycastle.operator.DefaultDigestAlgorithmIdentifierFinder());
        generator.setCertReq(true);
        return generator.generate(NISTObjectIdentifiers.id_sha256, new byte[32], nonce);
    }
}
