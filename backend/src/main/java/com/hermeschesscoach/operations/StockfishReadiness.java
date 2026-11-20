package com.hermeschesscoach.operations;

import com.hermeschesscoach.service.StockfishService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/** Public status only. One bounded probe per TTL; concurrent health callers never queue on a probe lock. */
@Component("stockfish")
public final class StockfishReadiness implements HealthIndicator {
    @FunctionalInterface interface Probe { boolean check() throws IOException, InterruptedException; }
    private final Probe probe;
    private final LongSupplier clock;
    private final long ttl;
    private final AtomicBoolean checking = new AtomicBoolean();
    private volatile Health cached = Health.down().build();
    private volatile long expires;
    private volatile boolean checked;

    @Autowired
    public StockfishReadiness(StockfishService engine,
            @Value("${stockfish.health.timeout-millis:1000}") long budget,
            @Value("${stockfish.health.cache-millis:30000}") long ttlMillis) {
        this(() -> engine.checkReady(budget), ttlMillis, System::nanoTime);
        if (budget < 100 || budget > 5000) throw new IllegalArgumentException("Probe budget must be 100–5000 ms");
    }

    StockfishReadiness(Probe probe, long ttlMillis, LongSupplier clock) {
        if (ttlMillis < 1000 || ttlMillis > 600000) throw new IllegalArgumentException("Probe TTL must be 1–600 seconds");
        this.probe = probe; this.clock = clock; this.ttl = TimeUnit.MILLISECONDS.toNanos(ttlMillis);
    }

    @Override public Health health() {
        long now = clock.getAsLong();
        if ((checked && now - expires < 0) || !checking.compareAndSet(false, true)) return cached;
        try {
            try { cached = probe.check() ? Health.up().build() : Health.down().build(); }
            catch (InterruptedException cancelled) { Thread.currentThread().interrupt(); cached = Health.down().build(); }
            catch (IOException | RuntimeException unavailable) { cached = Health.down().build(); }
            expires = clock.getAsLong() + ttl; checked = true;
            return cached;
        } finally { checking.set(false); }
    }
}
