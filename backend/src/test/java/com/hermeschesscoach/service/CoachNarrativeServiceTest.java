package com.hermeschesscoach.service;

import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachNarrativeServiceTest {

    private final CoachInsightsService insightsService = new CoachInsightsService(
            Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC), ZoneOffset.UTC);

    @Test
    void shouldUseTheAiWhenItReturnsTextAndNeverSendPersonalData() {
        CapturingAi ai = new CapturingAi(true,
                "Your king safety is the priority. Solve ten loose-piece puzzles before your next session.");
        CoachNarrativeService service = new CoachNarrativeService(ai);

        var response = service.narrate(sampleInsights());

        assertEquals("AI", response.source());
        assertEquals(ai.reply, response.narrative());
        assertNotNull(response.headline());
        assertFalse(response.drills().isEmpty());
        assertTrue(ai.lastPrompt.contains("\"games\""));
        assertFalse(ai.lastPrompt.toLowerCase(Locale.ROOT).contains("alice"));
        assertFalse(ai.lastPrompt.contains("https://"));
        assertFalse(ai.lastPrompt.contains("bob"));
    }

    @Test
    void shouldFallBackToDeterministicAdviceWhenTheAiIsUnavailable() {
        CapturingAi ai = new CapturingAi(false, null);
        CoachNarrativeService service = new CoachNarrativeService(ai);

        var response = service.narrate(sampleInsights());

        assertEquals("RULE_BASED", response.source());
        assertTrue(response.narrative().toLowerCase(Locale.ROOT).contains("brilliant"));
        assertTrue(response.narrative().toLowerCase(Locale.ROOT).contains("mistake"));
        assertFalse(response.drills().isEmpty());
        assertTrue(response.drills().size() <= 3);
    }

    @Test
    void shouldGiveAGeneralPlanWhenThereAreNoGames() {
        CapturingAi ai = new CapturingAi(true, "This text must not be used.");
        CoachNarrativeService service = new CoachNarrativeService(ai);

        var response = service.narrate(insightsService.build(
                CoachDataset.empty(), List.of("alice"), null, null));

        assertEquals("RULE_BASED", response.source());
        assertTrue(response.narrative().toLowerCase(Locale.ROOT).contains("no games"));
        assertFalse(response.drills().isEmpty());
    }

    private com.hermeschesscoach.dto.CoachInsightsResponse sampleInsights() {
        CoachGameRecord game = new CoachGameRecord(
                "https://www.chess.com/game/live/1", "alice", "WHITE", 1500, "bob", "win",
                "2026-01-01T10:00:00Z", "C20", "King's Pawn Game", 30,
                List.of(
                        new CoachFlaggedMove(3, 2, "WHITE", "Qh5", "d1h5", "before", "after",
                                "MISTAKE", 90, "OPENING", "QUEEN", "h5", List.of("QUEEN_EARLY")),
                        new CoachFlaggedMove(21, 11, "WHITE", "Nf3", "g1f3", "before", "after",
                                "BLUNDER", 320, "MIDDLEGAME", "KNIGHT", "f3",
                                List.of("HANGING_PIECE"))),
                1, 45.0, CoachGameRecord.CURRENT_METRICS_VERSION);

        return insightsService.build(
                new CoachDataset("2026-01-02T00:00:00Z", List.of(game)),
                List.of("alice"), null, null);
    }

    private static final class CapturingAi implements CoachAiClient {
        private final boolean enabled;
        private final String reply;
        private String lastPrompt;

        private CapturingAi(boolean enabled, String reply) {
            this.enabled = enabled;
            this.reply = reply;
        }

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public String generate(String systemPrompt, String userPrompt) {
            this.lastPrompt = userPrompt;
            return reply;
        }
    }
}
