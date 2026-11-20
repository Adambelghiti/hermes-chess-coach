package com.hermeschesscoach.security;

import com.hermeschesscoach.AuthenticatedBackendTest;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import static org.junit.jupiter.api.Assertions.*;

class ConfiguredTokensTest {
    @Test void failsClosedForMissingMalformedOrAmbiguousCredentials() {
        String hash = AuthenticatedBackendTest.hash(java.util.UUID.randomUUID().toString());
        for (String invalid : new String[]{"", "alice:USER:not-a-hash", "alice:ADMIN:" + hash,
                "alice:USER:" + hash + ";alice:USER:" + hash, "alice:USER:" + hash + ";bob:USER:" + hash}) {
            var error = assertThrows(IllegalArgumentException.class, () -> new ConfiguredTokens(invalid));
            assertFalse(error.getMessage().contains(hash));
        }
    }

    @Test void validatesHashWithoutStoringTokenOrGrantingOperationsToUser() {
        String token = java.util.UUID.randomUUID().toString().replace("-", "").repeat(2);
        var tokens = new ConfiguredTokens("alice:USER:" + AuthenticatedBackendTest.hash(token));
        var principal = tokens.introspect(token);
        assertEquals("alice", principal.getName());
        assertEquals(java.util.List.of("ROLE_USER"), principal.getAuthorities().stream().map(Object::toString).toList());
        assertThrows(BadOpaqueTokenException.class, () -> tokens.introspect(token + "x"));
        assertThrows(BadOpaqueTokenException.class, () -> tokens.introspect("short"));
    }
}
