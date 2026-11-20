package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewMetricsTest {
    @Test void terminalCountsAndDurationAreRecordedOnceWithoutIdentifiersAsTags() throws Exception {
        var review = mock(GameReviewService.class);
        when(review.analyzeGame("*", 12)).thenReturn(new GameAnalysisResponse(0, List.of(), List.of()));
        var registry = new SimpleMeterRegistry();
        try (var jobs = new ReviewJobService(review, 1, 1, 5000, 10, 60000)) {
            jobs.observe(registry);
            String id = jobs.submit(new GameReviewRequest("*", 12)).id();
            ReviewJobServiceTest.await(() -> jobs.status(id).state() == ReviewJobState.SUCCEEDED);
            assertEquals(1, registry.get("hermes.review.duration").tag("state", "SUCCEEDED").timer().count());
            jobs.cancel(id);
            assertEquals(1, registry.get("hermes.review.duration").tag("state", "SUCCEEDED").timer().count());
            assertEquals(0.0, registry.get("hermes.review.active").gauge().value());
            assertEquals(1.0, registry.get("hermes.review.retained").gauge().value());
            assertTrue(registry.getMeters().stream().flatMap(m -> m.getId().getTags().stream())
                    .noneMatch(tag -> tag.getValue().equals(id)));
        }
    }
}
