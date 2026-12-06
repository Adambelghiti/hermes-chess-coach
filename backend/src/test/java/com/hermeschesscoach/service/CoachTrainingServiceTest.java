package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachTrainingDrill;
import com.hermeschesscoach.dto.CoachTrainingPlan;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachTrainingServiceTest {

    @TempDir
    Path directory;

    private final CoachInsightsService insights = new CoachInsightsService(
            Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC), ZoneOffset.UTC);

    private final CoachDataset dataset = new CoachDataset("2026-01-03T00:00:00Z", List.of(
            game("2026-01-01T10:00:00Z", "https://chess.com/1",
                    flagged(1, "WHITE", "Qd3", "MISTAKE", "OPENING", "QUEEN", "d3",
                            List.of("HANGING_PIECE")),
                    flagged(2, "WHITE", "Qh6", "MISTAKE", "MIDDLEGAME", "QUEEN", "h6",
                            List.of("HANGING_PIECE")),
                    flagged(3, "WHITE", "Qa4", "MISTAKE", "ENDGAME", "QUEEN", "a4",
                            List.of("QUEEN_EARLY"))),
            game("2026-01-02T10:00:00Z", "https://chess.com/2",
                    flagged(1, "WHITE", "Qa3", "MISTAKE", "MIDDLEGAME", "QUEEN", "a3",
                            List.of("HANGING_PIECE")),
                    flagged(2, "WHITE", "Qd4", "MISTAKE", "OPENING", "QUEEN", "d4",
                            List.of("QUEEN_EARLY")))));

    private CoachTrainingService service() {
        return new CoachTrainingService(
                insights,
                new CoachTrainingStore(directory.toString()),
                new CoachStore(directory.toString()),
                new CoachAccountService("alice"),
                Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC),
                ZoneOffset.UTC);
    }

    @Test
    void buildsDrillsFromTheWeakestAxesAndComparesTheNextDayRadar() {
        CoachTrainingPlan plan = service().plan(dataset, List.of("alice"),
                LocalDate.of(2026, 1, 1), null, null);

        assertEquals("2026-01-01", plan.date());
        assertEquals(3, plan.drills().size());
        assertEquals(0, plan.completedToday());
        assertEquals(0, plan.streak());

        CoachTrainingDrill tactics = plan.drills().getFirst();
        assertEquals("TACTICS", tactics.id());
        assertEquals("TACTICS", tactics.axis());
        assertEquals(67.0, tactics.currentShare());
        assertEquals(50.0, tactics.nextDayShare());
        assertFalse(tactics.completedToday());
        assertEquals(0, tactics.completions());

        CoachTrainingDrill queenSide = plan.drills().get(1);
        assertEquals("QUEEN_SIDE", queenSide.id());
        assertEquals(67.0, queenSide.currentShare());
        assertEquals(100.0, queenSide.nextDayShare());

        CoachTrainingDrill opening = plan.drills().get(2);
        assertEquals("OPENING", opening.id());
        assertEquals(33.0, opening.currentShare());
        assertEquals(50.0, opening.nextDayShare());
    }

    @Test
    void topsUpWithGenericDrillsWhenThereAreFewWeaknesses() {
        CoachDataset sparse = new CoachDataset("2026-01-03T00:00:00Z", List.of(
                game("2026-01-01T10:00:00Z", "https://chess.com/1",
                        flagged(1, "WHITE", "e4", "MISTAKE", "OPENING", "PAWN", "e4",
                                List.of("QUEEN_EARLY")))));

        CoachTrainingPlan plan = service().plan(sparse, List.of("alice"),
                LocalDate.of(2026, 1, 1), null, null);

        assertEquals(3, plan.drills().size());
        assertEquals("OPENING", plan.drills().get(0).id());
        assertEquals("KING_SIDE", plan.drills().get(1).id());
        assertEquals("GENERIC_1", plan.drills().get(2).id());
        assertNull(plan.drills().get(2).axis());
        assertNull(plan.drills().get(2).currentShare());
    }

    @Test
    void completingADrillPersistsItAndUpdatesTheStreak() {
        CoachTrainingService service = service();

        CoachTrainingPlan plan = service.complete(dataset, List.of("alice"),
                LocalDate.of(2026, 1, 1), "TACTICS", null, null);

        assertEquals(1, plan.completedToday());
        assertEquals(1, plan.streak());
        assertEquals(1, plan.longestStreak());
        CoachTrainingDrill tactics = plan.drills().getFirst();
        assertTrue(tactics.completedToday());
        assertEquals(1, tactics.completions());
        assertEquals(1, tactics.streak());

        // Completing the same drill twice on the same day must not inflate it.
        CoachTrainingPlan repeated = service.complete(dataset, List.of("alice"),
                LocalDate.of(2026, 1, 1), "TACTICS", null, null);
        assertEquals(1, repeated.drills().getFirst().completions());
    }

    @Test
    void rejectsAnUnknownDrill() {
        assertThrows(IllegalArgumentException.class, () -> service().complete(
                dataset, List.of("alice"), LocalDate.of(2026, 1, 1), "NOT_A_DRILL", null, null));
    }

    @Test
    void streakStillCountsTheRunEndingYesterday() {
        Set<LocalDate> days = Set.of(
                LocalDate.of(2025, 12, 30),
                LocalDate.of(2025, 12, 31));

        assertEquals(2, CoachTrainingService.streak(days, LocalDate.of(2026, 1, 1)));
        assertEquals(0, CoachTrainingService.streak(days, LocalDate.of(2026, 1, 2)));
        assertEquals(2, CoachTrainingService.longestStreak(days));
    }

    @Test
    void longestStreakIgnoresGaps() {
        Set<LocalDate> days = Set.of(
                LocalDate.of(2025, 12, 28),
                LocalDate.of(2025, 12, 30),
                LocalDate.of(2025, 12, 31),
                LocalDate.of(2026, 1, 1));

        assertEquals(3, CoachTrainingService.longestStreak(days));
        assertEquals(3, CoachTrainingService.streak(days, LocalDate.of(2026, 1, 1)));
    }

    private static CoachGameRecord game(String playedAt, String url, CoachFlaggedMove... flagged) {
        return new CoachGameRecord(url, "alice", "WHITE", 1200, "opponent", "WIN", playedAt,
                "C20", "King's Pawn Game", 40, List.of(flagged), 0, 40.0,
                CoachGameRecord.CURRENT_METRICS_VERSION, "blitz", List.of());
    }

    private static CoachFlaggedMove flagged(int ply, String color, String san,
            String classification, String phase, String piece, String square,
            List<String> patterns) {
        return new CoachFlaggedMove(ply, ply, color, san, "a1a2", "before", "after",
                classification, 120, phase, piece, square, patterns);
    }
}
