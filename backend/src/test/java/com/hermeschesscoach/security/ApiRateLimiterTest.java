package com.hermeschesscoach.security;

import org.junit.jupiter.api.Test;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class ApiRateLimiterTest {
    @Test void quotasAreSeparatePerIdentityAndResetWithMonotonicTime() {
        AtomicLong now = new AtomicLong();
        var limiter = new ApiRateLimiter(Set.of("alice", "bob"), 3, 1, now::get);
        assertEquals(0, limiter.admit("alice", true));
        assertEquals(60, limiter.admit("alice", true));
        assertEquals(0, limiter.admit("bob", true));
        assertEquals(0, limiter.admit("alice", false));
        assertEquals(0, limiter.admit("alice", false));
        assertEquals(60, limiter.admit("alice", false));
        now.set(TimeUnit.SECONDS.toNanos(59));
        assertEquals(1, limiter.admit("alice", true));
        now.set(TimeUnit.MINUTES.toNanos(1));
        assertEquals(0, limiter.admit("alice", true));
        assertTrue(limiter.admit("unknown", false) > 0);
        assertEquals(4, limiter.rejected());
    }

    @Test void simultaneousSubmissionsCannotOverspendQuota() throws Exception {
        var limiter = new ApiRateLimiter(Set.of("alice"), 100, 2);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var calls = java.util.stream.IntStream.range(0, 40)
                    .mapToObj(i -> (Callable<Long>) () -> limiter.admit("alice", true)).toList();
            int admitted = 0;
            for (var call : pool.invokeAll(calls)) if (call.get() == 0) admitted++;
            assertEquals(2, admitted);
            assertEquals(38, limiter.rejected());
        }
    }
}
