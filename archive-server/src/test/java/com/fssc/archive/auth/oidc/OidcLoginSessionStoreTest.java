package com.fssc.archive.auth.oidc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fssc.archive.auth.AuthException;

class OidcLoginSessionStoreTest {

    private final OidcLoginSessionStore store = new OidcLoginSessionStore();

    @Test
    void createsIndependentStateNonceAndPkceVerifier() {
        OidcLoginSessionStore.LoginSession session = store.create(300);

        assertEquals(43, session.state().length());
        assertEquals(43, session.nonce().length());
        assertEquals(43, session.codeVerifier().length());
        assertNotEquals(session.state(), session.nonce());
        assertNotEquals(session.state(), session.codeVerifier());
        assertNotEquals(session.nonce(), session.codeVerifier());
        assertTrue(session.expiresAt().isAfter(Instant.now()));
    }

    @Test
    void keepsReturnPathBoundToLoginState() {
        OidcLoginSessionStore.LoginSession session = store.create(300, "/lifecycle?scan=ASV1.test");

        assertEquals("/lifecycle?scan=ASV1.test", store.consume(session.state()).returnPath());
    }

    @Test
    void stateCanOnlyBeConsumedOnce() {
        OidcLoginSessionStore.LoginSession session = store.create(300);

        assertEquals(session, store.consume(session.state()));
        assertThrows(AuthException.class, () -> store.consume(session.state()));
    }

    @Test
    void expiredStateIsRejectedAndRemoved() {
        OidcLoginSessionStore.LoginSession created = store.create(300);
        OidcLoginSessionStore.LoginSession expired = new OidcLoginSessionStore.LoginSession(
                created.state(), created.nonce(), created.codeVerifier(), Instant.now().minusSeconds(1), "");
        sessions().put(created.state(), expired);

        assertThrows(AuthException.class, () -> store.consume(created.state()));
        assertTrue(sessions().isEmpty());
    }

    @Test
    void missingStateIsRejected() {
        assertThrows(AuthException.class, () -> store.consume(" "));
    }

    @SuppressWarnings("unchecked")
    private Map<String, OidcLoginSessionStore.LoginSession> sessions() {
        return (Map<String, OidcLoginSessionStore.LoginSession>) ReflectionTestUtils.getField(store, "sessions");
    }
}
