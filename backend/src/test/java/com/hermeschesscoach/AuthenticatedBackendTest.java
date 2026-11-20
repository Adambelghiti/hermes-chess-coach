package com.hermeschesscoach;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;

/** Runtime-only test credentials, never deployable defaults or an authentication bypass. */
@TestPropertySource(properties = {"hermes.rate.requests-per-minute=10000", "hermes.rate.reviews-per-minute=10000",
        "review.jobs.max-active-per-caller=100"})
public abstract class AuthenticatedBackendTest {
    private static String randomToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static final Map<String, String> TOKENS = Map.of("alice", randomToken(), "bob", randomToken(), "ops", randomToken());

    public static String bearer(String user) { return "Bearer " + TOKENS.get(user); }

    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }

    @DynamicPropertySource
    static void authentication(DynamicPropertyRegistry properties) {
        properties.add("hermes.auth.tokens", () -> "alice:USER:" + hash(TOKENS.get("alice"))
                + ";bob:USER:" + hash(TOKENS.get("bob")) + ";ops:OPS:" + hash(TOKENS.get("ops")));
        properties.add("hermes.cors.origins", () -> "http://localhost:4200");
    }
}
