package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoachAccountServiceTest {

    @Test
    void shouldNormalizeAndDeduplicateConfiguredAccounts() {
        CoachAccountService service = new CoachAccountService(" Alice, BOB ,alice ");

        assertEquals(List.of("alice", "bob"), service.accounts());
    }

    @Test
    void shouldReturnAnEmptyListWhenNoAccountsAreConfigured() {
        assertEquals(List.of(), new CoachAccountService("").accounts());
        assertEquals(List.of(), new CoachAccountService(null).accounts());
    }

    @Test
    void shouldRejectInvalidUsernames() {
        assertThrows(IllegalArgumentException.class, () -> new CoachAccountService("bad name"));
        assertThrows(IllegalArgumentException.class, () -> new CoachAccountService("alice,"));
    }

    @Test
    void shouldRejectMoreThanTwoAccounts() {
        assertThrows(IllegalArgumentException.class,
                () -> new CoachAccountService("alice,bob,carol"));
    }
}
