package com.hermeschesscoach.service;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.security.Principal;

/**
 * Resolves which authenticated owner a request belongs to. Coach data is stored
 * per owner so one bearer token can never read or mutate another caller's
 * dataset, puzzle progress, training history or practice games.
 *
 * <p>The name is restricted to the same alphabet as the configured tokens, which
 * also keeps it safe to use as a directory name.</p>
 */
public final class CoachOwner {

    /** Owner used for unauthenticated callers and for data written before ownership. */
    public static final String DEFAULT = "default";

    private static final String PATTERN = "[A-Za-z0-9_-]{1,64}";

    private CoachOwner() {}

    /** The authenticated principal's name, or {@link #DEFAULT} when unauthenticated. */
    public static String current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return DEFAULT;
        }
        String name = authentication.getName();
        if (name == null || name.isBlank() || "anonymousUser".equals(name)) {
            return DEFAULT;
        }
        return normalize(name);
    }

    /** The owner for an injected {@link Principal}, or {@link #DEFAULT} when absent. */
    public static String of(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            return DEFAULT;
        }
        return normalize(principal.getName());
    }

    /**
     * Validates an owner name. Blank values mean the default owner; anything that
     * is not a short alphanumeric/dash/underscore name is rejected so it can never
     * escape the data directory.
     */
    public static String normalize(String owner) {
        if (owner == null || owner.isBlank()) {
            return DEFAULT;
        }
        String trimmed = owner.trim();
        if (!trimmed.matches(PATTERN)) {
            throw new IllegalArgumentException("Invalid owner");
        }
        return trimmed;
    }
}
