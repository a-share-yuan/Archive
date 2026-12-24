package com.fssc.archive.auth.oidc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.auth.AuthException;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

class OidcClientServiceTest {

    private static final String ISSUER = "https://idp.example";
    private static final String CLIENT_ID = "archive-client";
    private static final String NONCE = "expected-nonce";
    private static KeyPair signingKey;
    private static KeyPair otherKey;

    private final OidcProperties properties = new OidcProperties();
    private final OidcLoginSessionStore sessionStore = new OidcLoginSessionStore();
    private final HttpClient httpClient = mock(HttpClient.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private OidcClientService service;

    @BeforeAll
    static void createKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        signingKey = generator.generateKeyPair();
        otherKey = generator.generateKeyPair();
    }

    @BeforeEach
    void setUp() {
        properties.setEnabled(true);
        properties.setIssuer(ISSUER);
        properties.setClientId(CLIENT_ID);
        properties.setClientSecret("external-test-secret");
        properties.setAuthorizationEndpoint(ISSUER + "/authorize");
        properties.setTokenEndpoint(ISSUER + "/token");
        properties.setJwksUri(ISSUER + "/jwks");
        properties.setRedirectUri("https://archive.example/api/auth/oidc/callback");
        service = new OidcClientService(properties, objectMapper, sessionStore, httpClient);
    }

    @Test
    void authorizationRequestUsesPkceS256AndOneTimeState() throws Exception {
        OidcClientService.AuthorizationRequest request = service.createAuthorizationRequest();
        Map<String, String> query = query(request.url());
        OidcLoginSessionStore.LoginSession session = sessionStore.consume(query.get("state"));

        String expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(session.codeVerifier().getBytes(StandardCharsets.US_ASCII)));

        assertEquals("code", query.get("response_type"));
        assertEquals(CLIENT_ID, query.get("client_id"));
        assertEquals("S256", query.get("code_challenge_method"));
        assertEquals(expectedChallenge, query.get("code_challenge"));
        assertEquals(session.nonce(), query.get("nonce"));
        assertNotEquals(session.state(), session.codeVerifier());
        assertThrows(AuthException.class, () -> sessionStore.consume(query.get("state")));
    }

    @Test
    void disabledOidcRejectsAuthorizationRequest() {
        properties.setEnabled(false);

        assertThrows(AuthException.class, service::createAuthorizationRequest);
    }

    @Test
    void validRs256TokenWithExpectedClaimsIsAccepted() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(signingKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");

        Claims claims = service.verifyIdToken(token, NONCE);

        assertEquals("subject-1", claims.getSubject());
        assertEquals(ISSUER, claims.getIssuer());
    }

    @Test
    void wrongIssuerIsRejected() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(signingKey.getPrivate(), "key-1", "https://other.example", CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");

        assertThrows(AuthException.class, () -> service.verifyIdToken(token, NONCE));
    }

    @Test
    void wrongAudienceIsRejected() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(signingKey.getPrivate(), "key-1", ISSUER, "other-client",
                NONCE, Instant.now().plusSeconds(300), "subject-1");

        assertThrows(AuthException.class, () -> service.verifyIdToken(token, NONCE));
    }

    @Test
    void wrongNonceIsRejected() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(signingKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");

        assertThrows(AuthException.class, () -> service.verifyIdToken(token, "different-nonce"));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(signingKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                NONCE, Instant.now().minusSeconds(60), "subject-1");

        assertThrows(AuthException.class, () -> service.verifyIdToken(token, NONCE));
    }

    @Test
    void tokenSignedByAnotherKeyIsRejected() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(otherKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");

        assertThrows(AuthException.class, () -> service.verifyIdToken(token, NONCE));
    }

    @Test
    void missingSubjectIsRejected() throws Exception {
        stubJwks(jwks(signingKey.getPublic(), "key-1"));
        String token = token(signingKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), null);

        assertThrows(AuthException.class, () -> service.verifyIdToken(token, NONCE));
    }

    @Test
    void unknownKeyIdRefreshesJwksAndRejectsWhenStillMissing() throws Exception {
        HttpResponse<String> first = response(200, jwks(signingKey.getPublic(), "key-1"));
        HttpResponse<String> refreshed = response(200, jwks(otherKey.getPublic(), "key-2"));
        AtomicInteger fetches = new AtomicInteger();
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenAnswer(invocation -> fetches.getAndIncrement() == 0 ? first : refreshed);
        String current = token(signingKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");
        assertEquals("subject-1", service.verifyIdToken(current, NONCE).getSubject());

        String rotated = token(otherKey.getPrivate(), "key-2", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");

        assertEquals("subject-1", service.verifyIdToken(rotated, NONCE).getSubject());
        verify(httpClient, times(2)).send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());

        String missing = token(signingKey.getPrivate(), "missing", ISSUER, CLIENT_ID,
                NONCE, Instant.now().plusSeconds(300), "subject-1");
        assertThrows(AuthException.class, () -> service.verifyIdToken(missing, NONCE));
        verify(httpClient, times(3)).send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    @Test
    void codeExchangeSendsVerifierConsumesStateAndAcceptsValidIdToken() throws Exception {
        String returnPath = "/lifecycle?scan=ASV1.signed-token";
        OidcClientService.AuthorizationRequest authorization = service.createAuthorizationRequest(returnPath);
        String state = query(authorization.url()).get("state");
        OidcLoginSessionStore.LoginSession session = sessions().get(state);
        HttpResponse<String> tokenResponse = response(200, objectMapper.writeValueAsString(Map.of(
                "id_token", token(signingKey.getPrivate(), "key-1", ISSUER, CLIENT_ID,
                        session.nonce(), Instant.now().plusSeconds(300), "subject-1"))));
        HttpResponse<String> jwksResponse = response(200, jwks(signingKey.getPublic(), "key-1"));
        AtomicReference<String> tokenForm = new AtomicReference<>();
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenAnswer(invocation -> {
                    HttpRequest request = invocation.getArgument(0);
                    if (request.uri().toString().equals(properties.getTokenEndpoint())) {
                        tokenForm.set(body(request));
                        return tokenResponse;
                    }
                    return jwksResponse;
                });

        OidcClientService.CodeExchange exchange = service.exchangeCode("authorization-code", state);

        assertEquals("subject-1", exchange.claims().getSubject());
        assertEquals(returnPath, exchange.returnPath());
        Map<String, String> form = query("https://archive.example/?" + tokenForm.get());
        assertEquals(session.codeVerifier(), form.get("code_verifier"));
        assertEquals("authorization-code", form.get("code"));
        assertEquals(properties.getClientSecret(), form.get("client_secret"));
        assertThrows(AuthException.class, () -> service.exchangeCode("authorization-code", state));
        verify(httpClient, times(2)).send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    private void stubJwks(String body) throws Exception {
        HttpResponse<String> jwksResponse = response(200, body);
        when(httpClient.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(jwksResponse);
    }

    @SuppressWarnings("unchecked")
    private Map<String, OidcLoginSessionStore.LoginSession> sessions() {
        return (Map<String, OidcLoginSessionStore.LoginSession>) org.springframework.test.util.ReflectionTestUtils
                .getField(sessionStore, "sessions");
    }

    private static HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    private static String token(java.security.PrivateKey key, String keyId, String issuer,
                                String audience, String nonce, Instant expiration, String subject) {
        var builder = Jwts.builder()
                .header().keyId(keyId).and()
                .issuer(issuer)
                .audience().add(audience).and()
                .claim("nonce", nonce)
                .issuedAt(Date.from(Instant.now().minusSeconds(120)))
                .expiration(Date.from(expiration));
        if (subject != null) builder.subject(subject);
        return builder.signWith(key, Jwts.SIG.RS256).compact();
    }

    private static String jwks(PublicKey key, String keyId) {
        RSAPublicKey rsa = (RSAPublicKey) key;
        return "{\"keys\":[{\"kty\":\"RSA\",\"kid\":\"" + keyId + "\",\"use\":\"sig\",\"alg\":\"RS256\","
                + "\"n\":\"" + unsigned(rsa.getModulus()) + "\",\"e\":\""
                + unsigned(rsa.getPublicExponent()) + "\"}]}";
    }

    private static String unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) bytes = Arrays.copyOfRange(bytes, 1, bytes.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String body(HttpRequest request) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CompletableFuture<String> result = new CompletableFuture<>();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer buffer) {
                byte[] bytes = new byte[buffer.remaining()];
                buffer.get(bytes);
                output.writeBytes(bytes);
            }

            @Override
            public void onError(Throwable error) {
                result.completeExceptionally(error);
            }

            @Override
            public void onComplete() {
                result.complete(output.toString(StandardCharsets.UTF_8));
            }
        });
        return result.join();
    }

    private static Map<String, String> query(String url) {
        Map<String, String> values = new HashMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return values;
    }
}
