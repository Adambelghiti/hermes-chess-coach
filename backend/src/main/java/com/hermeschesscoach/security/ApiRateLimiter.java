package com.hermeschesscoach.security;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.LongSupplier;

/** Fixed-window quotas; map cardinality is bounded by provisioned identities, never remote IPs/tokens. */
public final class ApiRateLimiter {
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(1);
    private static final class Bucket { long start; int requests, reviews; }
    private final Map<String, Bucket> buckets = new HashMap<>();
    private final int requests, reviews;
    private final LongSupplier clock;
    private final LongAdder rejected = new LongAdder();

    public ApiRateLimiter(Set<String> identities, int requests, int reviews) {
        this(identities, requests, reviews, System::nanoTime);
    }
    ApiRateLimiter(Set<String> identities, int requests, int reviews, LongSupplier clock) {
        if (requests < 1 || reviews < 1) throw new IllegalArgumentException("Rate limits must be positive");
        this.requests = requests; this.reviews = reviews; this.clock = clock;
        identities.forEach(id -> { Bucket b = new Bucket(); b.start = clock.getAsLong(); buckets.put(id, b); });
    }

    /** Returns Retry-After seconds, or zero when admitted. Rejected requests do not spend review quota. */
    public synchronized long admit(String identity, boolean review) {
        Bucket b = buckets.get(identity);
        if (b == null) { rejected.increment(); return 60; }
        long now = clock.getAsLong();
        if (now - b.start >= WINDOW) { b.start = now; b.requests = 0; b.reviews = 0; }
        if (b.requests >= requests || (review && b.reviews >= reviews)) {
            rejected.increment();
            return Math.max(1, (WINDOW - (now - b.start) + TimeUnit.SECONDS.toNanos(1) - 1) / TimeUnit.SECONDS.toNanos(1));
        }
        b.requests++;
        if (review) b.reviews++;
        return 0;
    }
    public long rejected() { return rejected.sum(); }
}
