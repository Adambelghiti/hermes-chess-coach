package com.hermeschesscoach.operations;

import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class StockfishReadinessTest {
    @Test void cachesSuccessAndFailureUntilTtlWithoutLeakingDetails() {
        AtomicLong now = new AtomicLong(); AtomicInteger calls = new AtomicInteger();
        var health = new StockfishReadiness(() -> { if (calls.incrementAndGet() > 1) throw new IOException("private/engine/path"); return true; },
                1000, now::get);
        assertEquals(Status.UP, health.health().getStatus());
        assertEquals(Status.UP, health.health().getStatus());
        assertEquals(1, calls.get());
        now.set(TimeUnit.SECONDS.toNanos(1));
        assertEquals(Status.DOWN, health.health().getStatus());
        assertTrue(health.health().getDetails().isEmpty());
        assertEquals(2, calls.get());
    }

    @Test void concurrentHealthRequestsDoNotQueueOrStartDuplicateProbes() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        var health = new StockfishReadiness(() -> { calls.incrementAndGet(); entered.countDown(); release.await(); return true; },
                1000, System::nanoTime);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> { return health.health(); });
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertEquals(Status.DOWN, threads.submit(() -> { return health.health(); }).get(1, TimeUnit.SECONDS).getStatus());
            assertEquals(1, calls.get()); release.countDown();
            assertEquals(Status.UP, first.get(2, TimeUnit.SECONDS).getStatus());
        } finally { release.countDown(); }
    }

    @Test void interruptedProbePreservesCancellation() {
        var health = new StockfishReadiness(() -> { throw new InterruptedException("Cancelled"); }, 1000, System::nanoTime);
        try { assertEquals(Status.DOWN, health.health().getStatus()); assertTrue(Thread.currentThread().isInterrupted()); }
        finally { Thread.interrupted(); }
    }
}
