package com.hermeschesscoach.operations;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Operational counters for the coach. The metrics are deliberately aggregate
 * only: no usernames, game URLs or narrative text are used as tags.
 */
@Component
public class CoachMetrics {

    private final MeterRegistry registry;

    public CoachMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** A no-op instance for unit tests and for services constructed directly. */
    public static CoachMetrics noop() {
        return new CoachMetrics(null);
    }

    public void chessComFailure() {
        increment("coach.chesscom.failures",
                "Chess.com requests that failed after retries");
    }

    public void chessComRetry() {
        increment("coach.chesscom.retries", "Chess.com requests retried");
    }

    public void refreshFinished(Duration duration, boolean success) {
        if (registry == null || duration == null) {
            return;
        }
        Timer.builder("coach.refresh.duration")
                .description("Time to import and analyse a coach refresh")
                .tag("outcome", success ? "success" : "failure")
                .register(registry)
                .record(duration);
    }

    public void aiFailure() {
        increment("coach.ai.failures",
                "Narrative requests that fell back after an AI failure");
    }

    public void cacheHit(String cache) {
        incrementCache(cache, "hit");
    }

    public void cacheMiss(String cache) {
        incrementCache(cache, "miss");
    }

    private void incrementCache(String cache, String result) {
        if (registry == null) {
            return;
        }
        Counter.builder("coach.cache.requests")
                .tag("cache", cache)
                .tag("result", result)
                .register(registry)
                .increment();
    }

    private void increment(String name, String description) {
        if (registry == null) {
            return;
        }
        Counter.builder(name).description(description).register(registry).increment();
    }
}
