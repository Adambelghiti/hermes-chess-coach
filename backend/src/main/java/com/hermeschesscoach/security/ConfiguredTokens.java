package com.hermeschesscoach.security;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Local introspection for a small, operator-provisioned set of high-entropy bearer tokens. */
public final class ConfiguredTokens implements OpaqueTokenIntrospector {
    private record Entry(String owner, boolean operations, byte[] digest) {}
    private final List<Entry> entries;

    public ConfiguredTokens(String configuration) {
        if (configuration == null || configuration.isBlank() || configuration.length() > 16384) {
            throw new IllegalArgumentException("Configure HERMES_AUTH_TOKENS before starting the backend");
        }
        List<Entry> parsed = new ArrayList<>();
        Set<String> names = new HashSet<>(), hashes = new HashSet<>();
        for (String item : configuration.split(";", -1)) {
            String[] fields = item.split(":", -1);
            if (fields.length != 3 || !fields[0].matches("[A-Za-z0-9_-]{1,64}")
                    || !Set.of("USER", "OPS").contains(fields[1]) || !fields[2].matches("[a-fA-F0-9]{64}")
                    || !names.add(fields[0]) || !hashes.add(fields[2].toLowerCase(Locale.ROOT)) || parsed.size() >= 64) {
                throw new IllegalArgumentException("Invalid authentication configuration");
            }
            parsed.add(new Entry(fields[0], fields[1].equals("OPS"), HexFormat.of().parseHex(fields[2])));
        }
        entries = List.copyOf(parsed);
    }

    public Set<String> identities() { return entries.stream().map(Entry::owner).collect(java.util.stream.Collectors.toUnmodifiableSet()); }

    @Override public OAuth2AuthenticatedPrincipal introspect(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43,128}")) throw new BadOpaqueTokenException("Invalid bearer token");
        byte[] supplied = digest(token);
        Entry match = null;
        for (Entry entry : entries) if (MessageDigest.isEqual(supplied, entry.digest())) match = entry;
        if (match == null) throw new BadOpaqueTokenException("Invalid bearer token");
        List<org.springframework.security.core.GrantedAuthority> roles = match.operations() ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_OPS"))
                : List.of(new SimpleGrantedAuthority("ROLE_USER"));
        return new DefaultOAuth2AuthenticatedPrincipal(match.owner(), Map.of("sub", match.owner()), roles);
    }

    public static byte[] digest(String token) {
        try { return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable"); }
    }
}
