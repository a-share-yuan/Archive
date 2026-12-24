package com.fssc.archive.auth.oidc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fssc.archive.auth.ArchiveAuthProperties;
import com.fssc.archive.auth.AuthException;
import com.fssc.archive.auth.dto.LoginResponse;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

class OidcAuthControllerTest {

    private final OidcProperties properties = new OidcProperties();
    private final ArchiveAuthProperties authProperties = new ArchiveAuthProperties();
    private final OidcClientService clientService = mock(OidcClientService.class);
    private final OidcAuthService authService = mock(OidcAuthService.class);
    private final OidcLoginSessionStore sessionStore = mock(OidcLoginSessionStore.class);
    private final OidcAuthController controller = new OidcAuthController(
            properties, authProperties, clientService, authService, sessionStore);

    @BeforeEach
    void setUp() {
        properties.setSecureCookies(false);
        properties.setFrontendBaseUrl("http://127.0.0.1:8097/");
        properties.setLoginTtlSeconds(300);
    }

    @Test
    void configReportsBothLoginChannels() {
        properties.setEnabled(true);
        authProperties.setLocalLoginEnabled(false);

        assertEquals(true, controller.config().getData().get("enabled"));
        assertEquals(false, controller.config().getData().get("localLoginEnabled"));
    }

    @Test
    void loginSetsOneTimeStateCookieAndRedirects() {
        when(clientService.createAuthorizationRequest()).thenReturn(
                new OidcClientService.AuthorizationRequest("https://idp.example/authorize?state=abc", "abc"));

        ResponseEntity<Void> response = controller.login();

        assertEquals(HttpStatus.FOUND, response.getStatusCode());
        assertEquals("https://idp.example/authorize?state=abc", response.getHeaders().getLocation().toString());
        String cookie = response.getHeaders().getFirst("Set-Cookie");
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Max-Age=300"));
        assertFalse(cookie.contains("Secure"));
    }

    @Test
    void loginPassesSafeReturnPathToClient() {
        when(clientService.createAuthorizationRequest("/lifecycle?scan=ASV1.signed-token")).thenReturn(
                new OidcClientService.AuthorizationRequest("https://idp.example/authorize?state=abc", "abc"));

        ResponseEntity<Void> response = controller.login("/lifecycle?scan=ASV1.signed-token");

        assertEquals(HttpStatus.FOUND, response.getStatusCode());
        verify(clientService).createAuthorizationRequest("/lifecycle?scan=ASV1.signed-token");
    }

    @Test
    void loginRejectsExternalOrLoginReturnPaths() {
        when(clientService.createAuthorizationRequest("")).thenReturn(
                new OidcClientService.AuthorizationRequest("https://idp.example/authorize?state=abc", "abc"));

        ResponseEntity<Void> external = controller.login("https://other.example/");
        ResponseEntity<Void> login = controller.login("/login?redirect=/dashboard");

        verify(clientService, org.mockito.Mockito.times(2)).createAuthorizationRequest("");
        assertEquals(HttpStatus.FOUND, external.getStatusCode());
        assertEquals(HttpStatus.FOUND, login.getStatusCode());
    }

    @Test
    void callbackRejectsMissingOrMismatchedStateBeforeCodeExchange() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(new Cookie[] {new Cookie("archive_oidc_state", "expected")});

        assertThrows(AuthException.class, () -> controller.callback("code", "different", null, request));
        verifyNoInteractions(clientService, authService);
    }

    @Test
    void callbackExchangesCodeAndPlacesOnlyLocalTokenInFragment() {
        Claims claims = Jwts.claims().subject("subject-1").build();
        when(clientService.exchangeCode("code", "state")).thenReturn(
                new OidcClientService.CodeExchange(claims, "/lifecycle?scan=ASV1.signed-token"));
        when(authService.login(claims, "192.0.2.10")).thenReturn(new LoginResponse("local.jwt.value", null));
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(new Cookie[] {new Cookie("archive_oidc_state", "state")});
        when(request.getRemoteAddr()).thenReturn("192.0.2.10");

        ResponseEntity<Void> response = controller.callback("code", "state", null, request);

        assertEquals("http://127.0.0.1:8097/#/login?token=local.jwt.value"
                        + "&redirect=%2Flifecycle%3Fscan%3DASV1.signed-token",
                response.getHeaders().getLocation().toString());
        String cookie = response.getHeaders().getFirst("Set-Cookie");
        assertTrue(cookie.contains("Max-Age=0"));
        verify(clientService).exchangeCode("code", "state");
        verify(authService).login(claims, "192.0.2.10");
    }

    @Test
    void providerErrorClearsStateWithoutExchangingCode() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(new Cookie[] {new Cookie("archive_oidc_state", "state")});
        when(sessionStore.consume("state")).thenReturn(new OidcLoginSessionStore.LoginSession(
                "state", "nonce", "verifier", java.time.Instant.now().plusSeconds(300),
                "/lifecycle?scan=ASV1.signed-token"));

        ResponseEntity<Void> response = controller.callback(null, "state", "access_denied", request);

        assertEquals("http://127.0.0.1:8097/#/login?oidc=error"
                        + "&redirect=%2Flifecycle%3Fscan%3DASV1.signed-token",
                response.getHeaders().getLocation().toString());
        assertTrue(response.getHeaders().getFirst("Set-Cookie").contains("Max-Age=0"));
        verify(sessionStore).consume("state");
        verifyNoInteractions(clientService, authService);
    }
}
