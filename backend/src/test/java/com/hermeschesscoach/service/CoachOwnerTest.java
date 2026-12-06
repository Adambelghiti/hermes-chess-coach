package com.hermeschesscoach.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.security.Principal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoachOwnerTest {

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usesTheAuthenticatedPrincipalName() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("alice", "n/a", "ROLE_USER"));

        assertEquals("alice", CoachOwner.current());
    }

    @Test
    void fallsBackToTheDefaultOwnerWhenUnauthenticated() {
        SecurityContextHolder.clearContext();

        assertEquals(CoachOwner.DEFAULT, CoachOwner.current());
        assertEquals(CoachOwner.DEFAULT, CoachOwner.of(null));
    }

    @Test
    void blankOwnersFallBackToTheDefault() {
        assertEquals(CoachOwner.DEFAULT, CoachOwner.normalize(null));
        assertEquals(CoachOwner.DEFAULT, CoachOwner.normalize("   "));
        assertEquals(CoachOwner.DEFAULT, CoachOwner.of((Principal) () -> " "));
    }

    @Test
    void rejectsOwnerNamesThatCouldEscapeTheDataDirectory() {
        assertThrows(IllegalArgumentException.class, () -> CoachOwner.normalize("../etc"));
        assertThrows(IllegalArgumentException.class, () -> CoachOwner.normalize("a/b"));
        assertThrows(IllegalArgumentException.class, () -> CoachOwner.normalize("a\\b"));
        assertThrows(IllegalArgumentException.class, () -> CoachOwner.normalize("a".repeat(65)));
    }
}
