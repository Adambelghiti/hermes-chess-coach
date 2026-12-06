package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.operations.CoachMetrics;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class CoachReportCacheTest {

    private final CoachDataset dataset = new CoachDataset("2026-01-02T00:00:00Z", List.of());

    @Test
    void reusesInsightsForTheSameDatasetAndFilters() {
        CoachReportCache cache = new CoachReportCache(CoachMetrics.noop(), Clock.systemUTC());
        AtomicInteger loads = new AtomicInteger();

        CoachInsightsResponse first = cache.insights(dataset, "2026-01-01", 1000, 1500, 30,
                () -> report(loads.incrementAndGet()));
        CoachInsightsResponse second = cache.insights(dataset, "2026-01-01", 1000, 1500, 30,
                () -> report(loads.incrementAndGet()));

        assertSame(first, second);
        assertEquals(1, loads.get());
    }

    @Test
    void reloadsWhenTheFiltersOrDatasetChange() {
        CoachReportCache cache = new CoachReportCache(CoachMetrics.noop(), Clock.systemUTC());
        AtomicInteger loads = new AtomicInteger();

        cache.insights(dataset, "2026-01-01", null, null, 30,
                () -> report(loads.incrementAndGet()));
        cache.insights(dataset, "2026-01-01", 1200, null, 30,
                () -> report(loads.incrementAndGet()));
        cache.insights(new CoachDataset("2026-01-03T00:00:00Z", List.of()), "2026-01-01",
                null, null, 30, () -> report(loads.incrementAndGet()));

        assertEquals(3, loads.get());
    }

    @Test
    void cachesNarrativesForTheTtlThenRefreshes() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-02T00:00:00Z"));
        CoachReportCache cache = new CoachReportCache(CoachMetrics.noop(), clock);
        AtomicInteger loads = new AtomicInteger();

        CoachNarrativeResponse first = cache.narrative(dataset, "2026-01-01", null, null,
                () -> narrative(loads.incrementAndGet()));
        CoachNarrativeResponse second = cache.narrative(dataset, "2026-01-01", null, null,
                () -> narrative(loads.incrementAndGet()));
        assertSame(first, second);
        assertEquals(1, loads.get());

        clock.advance(CoachReportCache.NARRATIVE_TTL.plusSeconds(1));
        CoachNarrativeResponse third = cache.narrative(dataset, "2026-01-01", null, null,
                () -> narrative(loads.incrementAndGet()));
        assertNotSame(first, third);
        assertEquals(2, loads.get());
    }

    @Test
    void invalidateDropsCachedReports() {
        CoachReportCache cache = new CoachReportCache(CoachMetrics.noop(), Clock.systemUTC());
        AtomicInteger loads = new AtomicInteger();

        cache.insights(dataset, "2026-01-01", null, null, 30,
                () -> report(loads.incrementAndGet()));
        cache.invalidate();
        cache.insights(dataset, "2026-01-01", null, null, 30,
                () -> report(loads.incrementAndGet()));

        assertEquals(2, loads.get());
    }

    private static CoachInsightsResponse report(int games) {
        return new CoachInsightsResponse(
                List.of("alice"), "2026-01-02T00:00:00Z", "2026-01-01", games, 0,
                null, null, null, List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), 30);
    }

    private static CoachNarrativeResponse narrative(int version) {
        return new CoachNarrativeResponse("2026-01-01", "RULE_BASED", "Plan " + version,
                "Text " + version, List.of(), "2026-01-02T00:00:00Z");
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(java.time.Duration duration) {
            instant = instant.plus(duration);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }

        @Override public Clock withZone(ZoneId zone) { return this; }

        @Override public Instant instant() { return instant; }
    }
}
