package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.operations.CoachMetrics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Bounded in-memory cache for the expensive parts of the coach report. Insights
 * are pure functions of the persisted dataset and the filters, so the dataset's
 * generation timestamp is part of the key. Narratives have a short TTL because
 * they may call a local model, and a model outage must not be retried on every
 * page load.
 */
@Service
public class CoachReportCache {

    static final Duration NARRATIVE_TTL = Duration.ofMinutes(15);
    private static final int MAX_ENTRIES = 64;

    private final CoachMetrics metrics;
    private final Clock clock;
    private final Map<String, CoachInsightsResponse> insights =
            boundedCache();
    private final Map<String, CachedNarrative> narratives = boundedCache();

    @Autowired
    public CoachReportCache(CoachMetrics metrics) {
        this(metrics, Clock.systemUTC());
    }

    CoachReportCache(CoachMetrics metrics, Clock clock) {
        this.metrics = metrics == null ? CoachMetrics.noop() : metrics;
        this.clock = clock;
    }

    public CoachInsightsResponse insights(
            CoachDataset dataset,
            String date,
            Integer minRating,
            Integer maxRating,
            int trendDays,
            Supplier<CoachInsightsResponse> loader) {
        return insights(CoachOwner.DEFAULT, dataset, date, minRating, maxRating, trendDays, loader);
    }

    public CoachInsightsResponse insights(
            String owner,
            CoachDataset dataset,
            String date,
            Integer minRating,
            Integer maxRating,
            int trendDays,
            Supplier<CoachInsightsResponse> loader) {
        String key = insightsKey(CoachOwner.normalize(owner), dataset, date, minRating, maxRating,
                trendDays);
        CoachInsightsResponse cached = insights.get(key);
        if (cached != null) {
            metrics.cacheHit("insights");
            return cached;
        }
        metrics.cacheMiss("insights");
        CoachInsightsResponse value = loader.get();
        insights.put(key, value);
        return value;
    }

    public CoachNarrativeResponse narrative(
            CoachDataset dataset,
            String date,
            Integer minRating,
            Integer maxRating,
            Supplier<CoachNarrativeResponse> loader) {
        return narrative(CoachOwner.DEFAULT, dataset, date, minRating, maxRating, loader);
    }

    public CoachNarrativeResponse narrative(
            String owner,
            CoachDataset dataset,
            String date,
            Integer minRating,
            Integer maxRating,
            Supplier<CoachNarrativeResponse> loader) {
        String key = CoachOwner.normalize(owner) + "|" + datasetKey(dataset) + "|" + value(date)
                + "|" + value(minRating) + "|" + value(maxRating);
        CachedNarrative cached = narratives.get(key);
        Instant now = clock.instant();
        if (cached != null && cached.expiresAt().isAfter(now)) {
            metrics.cacheHit("narrative");
            return cached.value();
        }
        metrics.cacheMiss("narrative");
        CoachNarrativeResponse value = loader.get();
        narratives.put(key, new CachedNarrative(value, now.plus(NARRATIVE_TTL)));
        return value;
    }

    /** Called after a refresh so a new dataset is never served from an old key. */
    public synchronized void invalidate() {
        insights.clear();
        narratives.clear();
    }

    private String insightsKey(String owner, CoachDataset dataset, String date, Integer minRating,
            Integer maxRating, int trendDays) {
        return owner + "|" + datasetKey(dataset) + "|" + value(date) + "|" + value(minRating)
                + "|" + value(maxRating) + "|" + trendDays;
    }

    private String datasetKey(CoachDataset dataset) {
        return value(dataset == null ? null : dataset.generatedAt())
                + "|" + (dataset == null ? 0 : dataset.games().size());
    }

    private static String value(Object value) {
        return value == null ? "-" : value.toString();
    }

    private static <V> Map<String, V> boundedCache() {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > MAX_ENTRIES;
            }
        };
    }

    private record CachedNarrative(CoachNarrativeResponse value, Instant expiresAt) {}
}
