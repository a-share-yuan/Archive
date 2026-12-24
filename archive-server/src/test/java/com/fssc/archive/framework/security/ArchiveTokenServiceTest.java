package com.fssc.archive.framework.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.crypto.Sm2JwtCodec;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class ArchiveTokenServiceTest {

    private static final String HMAC_SECRET = "expected-test-key-that-is-at-least-32-bytes";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    @Test
    void testProfileParsesClaimsWithoutSecretOrSignatureValidation() {
        ArchiveTokenService service = legacyService();
        ReflectionTestUtils.setField(service, "verifySignature", false);
        String token = Jwts.builder()
                .subject("9001")
                .claim("username", "ui-test")
                .claim("tenantId", 1)
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(
                        "different-test-key-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertDoesNotThrow(service::checkSecret);
        LoginUser user = service.parseToken(token);

        assertEquals(9001L, user.getUserId());
        assertEquals("ui-test", user.getUsername());
        assertEquals(1L, user.getTenantId());
    }

    @Test
    void productionDefaultStillRejectsInvalidSignature() {
        ArchiveTokenService service = legacyService();
        String token = Jwts.builder()
                .subject("9001")
                .signWith(Keys.hmacShaKeyFor(
                        "different-test-key-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThrows(JwtException.class, () -> service.parseToken(token));
    }

    @Test
    void legacyModeSupportsHistoricalHmacAlgorithms() throws Exception {
        for (int length : new int[] {32, 48, 64}) {
            ArchiveTokenService service = legacyService();
            String secret = "a".repeat(length);
            ReflectionTestUtils.setField(service, "secret", secret);
            String token = service.createToken(user());

            assertEquals(length == 32 ? "HS256" : length == 48 ? "HS384" : "HS512", algorithm(token));
            assertEquals(9001L, service.parseToken(token).getUserId());
        }
    }

    @Test
    void dualCreatesSm2TokenVerifiableByIndependentJcaProvider() throws Exception {
        Sm2Keys keys = keys();
        ArchiveTokenService service = service("dual", keys);

        String token = service.createToken(user());
        String[] parts = token.split("\\.", -1);
        assertEquals("SM2", algorithm(token));
        Signature verifier = Signature.getInstance("SM3withSM2", BouncyCastleProvider.PROVIDER_NAME);
        verifier.initVerify(keys.pair().getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verifier.verify(URL_DECODER.decode(parts[2])));

        LoginUser parsed = service.parseToken(token);
        assertEquals(9001L, parsed.getUserId());
        assertEquals(7L, parsed.getTenantId());
        assertEquals("archive-user", parsed.getUsername());
        assertEquals(Set.of("ARCHIVE_CLERK"), parsed.getRoles());
        assertEquals(Set.of("archive:list"), parsed.getPerms());
    }

    @Test
    void dualAcceptsLegacyHmacToken() {
        ArchiveTokenService legacy = legacyService();
        ArchiveTokenService dual = service("dual", keys());

        assertEquals(9001L, dual.parseToken(legacy.createToken(user())).getUserId());
    }

    @Test
    void algorithmModesRejectTheOtherTokenFamily() {
        ArchiveTokenService legacy = legacyService();
        ArchiveTokenService dual = service("dual", keys());
        ArchiveTokenService sm = service("sm", keys());

        assertThrows(JwtException.class, () -> legacy.parseToken(dual.createToken(user())));
        assertThrows(JwtException.class, () -> sm.parseToken(legacy.createToken(user())));
        assertEquals(9001L, sm.parseToken(sm.createToken(user())).getUserId());
    }

    @Test
    void rejectsTamperedSm2PayloadAndUnsupportedAlgorithms() throws Exception {
        Sm2Keys keys = keys();
        ArchiveTokenService service = service("dual", keys);
        String[] parts = service.createToken(user()).split("\\.", -1);
        Map<String, Object> payload = new ObjectMapper().readValue(URL_DECODER.decode(parts[1]),
                new TypeReference<Map<String, Object>>() { });
        Map<String, Object> changed = new LinkedHashMap<>(payload);
        changed.put("username", "attacker");
        String tampered = parts[0] + "." + URL_ENCODER.encodeToString(
                new ObjectMapper().writeValueAsBytes(changed)) + "." + parts[2];

        assertThrows(JwtException.class, () -> service.parseToken(tampered));
        assertThrows(JwtException.class, () -> service.parseToken(unsigned("none")));
        assertThrows(JwtException.class, () -> service.parseToken(unsigned("RS256")));
    }

    @Test
    void rejectsExpiredSm2Token() throws Exception {
        Sm2Keys keys = keys();
        ArchiveTokenService service = service("dual", keys);
        Sm2JwtCodec codec = new Sm2JwtCodec(keys.privatePem(), keys.publicPem());
        String header = URL_ENCODER.encodeToString("{\"alg\":\"SM2\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = URL_ENCODER.encodeToString(("{\"sub\":\"9001\",\"tenantId\":7,\"exp\":"
                + (Instant.now().getEpochSecond() - 60) + "}").getBytes(StandardCharsets.UTF_8));
        String input = header + "." + payload;

        assertThrows(JwtException.class, () -> service.parseToken(input + "." + codec.sign(input)));
    }

    @Test
    void startupFailsClosedForMissingOrMismatchedSm2Keys() {
        ArchiveTokenService missing = service("dual", new Sm2Keys("", "", null));
        assertThrows(IllegalStateException.class, missing::checkSecret);

        Sm2Keys first = keys();
        Sm2Keys second = keys();
        ArchiveTokenService mismatched = service("dual",
                new Sm2Keys(first.privatePem(), second.publicPem(), null));
        assertThrows(IllegalStateException.class, mismatched::checkSecret);

        ArchiveTokenService sm = service("sm", first);
        ReflectionTestUtils.setField(sm, "secret", null);
        assertDoesNotThrow(sm::checkSecret);
    }

    private static ArchiveTokenService legacyService() {
        ArchiveTokenService service = new ArchiveTokenService(new ObjectMapper(),
                new ArchiveCryptoService("legacy"), new Sm2JwtCodec("", ""));
        configure(service, HMAC_SECRET);
        return service;
    }

    private static ArchiveTokenService service(String mode, Sm2Keys keys) {
        ArchiveTokenService service = new ArchiveTokenService(new ObjectMapper(),
                new ArchiveCryptoService(mode), new Sm2JwtCodec(keys.privatePem(), keys.publicPem()));
        configure(service, HMAC_SECRET);
        return service;
    }

    private static void configure(ArchiveTokenService service, String secret) {
        ReflectionTestUtils.setField(service, "secret", secret);
        ReflectionTestUtils.setField(service, "expireSeconds", 7200L);
        ReflectionTestUtils.setField(service, "verifySignature", true);
    }

    private static LoginUser user() {
        LoginUser user = new LoginUser();
        user.setUserId(9001L);
        user.setTenantId(7L);
        user.setUsername("archive-user");
        user.setRealName("档案用户");
        user.setRoles(Set.of("ARCHIVE_CLERK"));
        user.setPerms(Set.of("archive:list"));
        user.setFeatures(Set.of());
        return user;
    }

    private static String algorithm(String token) throws Exception {
        String[] parts = token.split("\\.", -1);
        return new ObjectMapper().readTree(URL_DECODER.decode(parts[0])).get("alg").asText();
    }

    private static String unsigned(String algorithm) {
        String header = URL_ENCODER.encodeToString(
                ("{\"alg\":\"" + algorithm + "\",\"typ\":\"JWT\"}").getBytes(StandardCharsets.UTF_8));
        String payload = URL_ENCODER.encodeToString(
                ("{\"sub\":\"9001\",\"exp\":" + (Instant.now().getEpochSecond() + 300) + "}")
                        .getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".";
    }

    private static Sm2Keys keys() {
        try {
            if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                Security.addProvider(new BouncyCastleProvider());
            }
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC", BouncyCastleProvider.PROVIDER_NAME);
            generator.initialize(new java.security.spec.ECGenParameterSpec("sm2p256v1"));
            KeyPair pair = generator.generateKeyPair();
            StringWriter privateOut = new StringWriter();
            try (JcaPEMWriter writer = new JcaPEMWriter(privateOut)) {
                writer.writeObject(pair.getPrivate());
            }
            StringWriter publicOut = new StringWriter();
            try (JcaPEMWriter writer = new JcaPEMWriter(publicOut)) {
                writer.writeObject(pair.getPublic());
            }
            return new Sm2Keys(privateOut.toString(), publicOut.toString(), pair);
        } catch (Exception ex) {
            throw new IllegalStateException("无法生成 SM2 测试密钥", ex);
        }
    }

    private record Sm2Keys(String privatePem, String publicPem, KeyPair pair) {
    }
}
