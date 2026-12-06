package com.hermeschesscoach.service;

import java.time.Duration;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Small retry helper for outbound calls. Attempts are capped, the delay grows
 * exponentially, and only failures the caller marks retryable are repeated.
 * Interrupts restore the thread flag and surface the last failure.
 */
public final class RetryBackoff {

    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private RetryBackoff() {}

    public static <T> T execute(
            Supplier<T> action,
            int maxAttempts,
            Duration baseDelay,
            Predicate<RuntimeException> retryable,
            Sleeper sleeper) {
        return execute(action, maxAttempts, baseDelay, retryable, sleeper, () -> { });
    }

    public static <T> T execute(
            Supplier<T> action,
            int maxAttempts,
            Duration baseDelay,
            Predicate<RuntimeException> retryable,
            Sleeper sleeper,
            Runnable onRetry) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        long base = Math.max(0, baseDelay == null ? 0 : baseDelay.toMillis());
        RuntimeException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return action.get();
            } catch (RuntimeException failure) {
                last = failure;
                if (attempt == maxAttempts || !retryable.test(failure)) {
                    throw failure;
                }
                onRetry.run();
                try {
                    sleeper.sleep(base * (1L << (attempt - 1)));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw failure;
                }
            }
        }
        throw last == null ? new IllegalStateException("retry produced no result") : last;
    }
}
