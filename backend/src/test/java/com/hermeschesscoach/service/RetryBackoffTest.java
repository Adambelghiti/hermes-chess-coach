package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetryBackoffTest {

    @Test
    void retriesUntilSuccessWithExponentialDelays() {
        AtomicInteger attempts = new AtomicInteger();
        List<Long> delays = new ArrayList<>();

        String result = RetryBackoff.execute(
                () -> {
                    if (attempts.incrementAndGet() < 3) {
                        throw new IllegalStateException("transient");
                    }
                    return "ok";
                },
                3,
                Duration.ofMillis(100),
                failure -> true,
                delays::add);

        assertEquals("ok", result);
        assertEquals(3, attempts.get());
        assertEquals(List.of(100L, 200L), delays);
    }

    @Test
    void doesNotRetryAFailureTheCallerMarksPermanent() {
        AtomicInteger attempts = new AtomicInteger();

        assertThrows(IllegalArgumentException.class, () -> RetryBackoff.execute(
                () -> {
                    attempts.incrementAndGet();
                    throw new IllegalArgumentException("bad request");
                },
                3,
                Duration.ofMillis(100),
                failure -> failure instanceof IllegalStateException,
                millis -> { }));

        assertEquals(1, attempts.get());
    }

    @Test
    void givesUpAfterTheConfiguredAttempts() {
        AtomicInteger attempts = new AtomicInteger();
        List<Long> delays = new ArrayList<>();

        assertThrows(IllegalStateException.class, () -> RetryBackoff.execute(
                () -> {
                    attempts.incrementAndGet();
                    throw new IllegalStateException("still down");
                },
                3,
                Duration.ofMillis(50),
                failure -> true,
                delays::add));

        assertEquals(3, attempts.get());
        assertEquals(List.of(50L, 100L), delays);
    }

    @Test
    void restoresTheInterruptFlagWhenSleepingIsInterrupted() {
        assertThrows(IllegalStateException.class, () -> RetryBackoff.execute(
                () -> {
                    throw new IllegalStateException("transient");
                },
                2,
                Duration.ofMillis(10),
                failure -> true,
                millis -> {
                    throw new InterruptedException("cancelled");
                }));

        assertTrue(Thread.currentThread().isInterrupted());
        Thread.interrupted();
    }

    @Test
    void rejectsANonPositiveAttemptBudget() {
        assertThrows(IllegalArgumentException.class, () -> RetryBackoff.execute(
                () -> "ok", 0, Duration.ZERO, failure -> true, millis -> { }));
    }
}
