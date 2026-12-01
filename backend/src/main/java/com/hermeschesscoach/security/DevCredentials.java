package com.hermeschesscoach.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Resolves operator tokens or, only in explicit development mode, an ephemeral process token. */
public final class DevCredentials {
    public static final String MISSING_MESSAGE =
            "Configure HERMES_AUTH_TOKENS before starting the backend, or activate the "
                    + "dev profile for a one-time local token (--spring.profiles.active=dev)";

    private static final Logger LOG = LoggerFactory.getLogger(DevCredentials.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private DevCredentials() {}

    public record Credential(String token, String configuration) {}

    public static String resolve(String configured, boolean devTokenEnabled, boolean production) {
        if (configured != null && !configured.isBlank()) return configured;
        if (!devTokenEnabled) throw new IllegalArgumentException(MISSING_MESSAGE);
        if (production) throw new IllegalArgumentException(MISSING_MESSAGE
                + " (generated development tokens are disabled in the production profile)");

        Credential credential = generate("dev");
        LOG.warn("HERMES_AUTH_TOKENS is not configured. Generated a development bearer token "
                + "for this process only: {}", credential.token());
        LOG.warn("Send it as 'Authorization: Bearer <token>'. Set HERMES_AUTH_TOKENS for "
                + "credentials that survive restarts.");
        return credential.configuration();
    }

    static Credential generate(String owner) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        String hash = HexFormat.of().formatHex(ConfiguredTokens.digest(token));
        return new Credential(token, owner + ":USER:" + hash);
    }
}
