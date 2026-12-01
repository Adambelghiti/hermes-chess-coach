package com.hermeschesscoach.security;

import com.hermeschesscoach.AuthenticatedBackendTest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DevCredentialsTest {

    @Test
    void failsClosedUnlessDevelopmentTokensAreExplicitlyEnabled() {
        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                () -> DevCredentials.resolve(" ", false, false));
        assertEquals(DevCredentials.MISSING_MESSAGE, missing.getMessage());

        assertThrows(IllegalArgumentException.class,
                () -> DevCredentials.resolve("", true, true));
    }

    @Test
    void keepsExplicitConfigurationUntouched() {
        String configured = "alice:USER:" + AuthenticatedBackendTest.hash("a".repeat(64));

        assertEquals(configured, DevCredentials.resolve(configured, true, false));
    }

    @Test
    void generatesUsableEphemeralDevelopmentCredential() {
        String configuration = DevCredentials.resolve("", true, false);
        assertTrue(configuration.matches("dev:USER:[0-9a-f]{64}"));

        DevCredentials.Credential credential = DevCredentials.generate("dev");
        assertTrue(credential.token().matches("[A-Za-z0-9_-]{43,128}"));
        assertEquals("dev", new ConfiguredTokens(credential.configuration())
                .introspect(credential.token()).getName());
    }
}
