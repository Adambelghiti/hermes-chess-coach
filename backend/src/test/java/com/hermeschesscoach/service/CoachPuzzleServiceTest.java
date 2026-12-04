package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachPuzzle;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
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
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachPuzzleServiceTest {

    private static final String START_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static final String AFTER_H4 =
            "rnbqkbnr/pppppppp/8/8/7P/8/PPPPPPP1/RNBQKBNR b KQkq h3 0 1";

    @TempDir
    Path directory;

    private CoachStore datasetStore;
    private CoachPuzzleStore progressStore;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        datasetStore = new CoachStore(directory.toString());
        progressStore = new CoachPuzzleStore(directory.toString());
    }

    private final CoachEngine engine = new CoachEngine() {
        @Override
        public StockfishEvaluationResponse evaluate(String fen, int depth) {
            return new StockfishEvaluationResponse("e2e4", 25, null, depth);
        }

        @Override
        public MultiPvResponse analyzeLines(String fen, int depth, int variations) {
            return new MultiPvResponse("e2e4", List.of(
                    new EngineLine(1, depth, 25, null, List.of("e2e4", "e7e5", "g1f3"))));
        }
    };

    @Test
    void shouldTurnAFlaggedMoveIntoADuePuzzleWithoutCallingTheEngineYet() {
        datasetStore.save(dataset());
        CoachPuzzleService service = service("2026-01-02T12:00:00Z");

        CoachPuzzlesResponse response = service.list(true, 20, null, null, null);

        assertEquals(1, response.total());
        assertEquals(1, response.due());
        CoachPuzzle puzzle = response.puzzles().getFirst();
        assertEquals("https://www.chess.com/game/live/1", puzzle.gameUrl());
        assertEquals(START_FEN, puzzle.fen());
        assertEquals("h2h4", puzzle.playedUci());
        assertEquals("h4", puzzle.playedSan());
        assertEquals("BLUNDER", puzzle.classification());
        assertEquals(320, puzzle.centipawnLoss());
        assertEquals("MIDDLEGAME", puzzle.phase());
        assertEquals(List.of("HANGING_PIECE"), puzzle.patterns());
        assertTrue(puzzle.due());
        assertNull(puzzle.dueDate());
        assertEquals(0, puzzle.attempts());
    }

    @Test
    void shouldAcceptTheBestMoveAndScheduleSpacedRepetition() {
        datasetStore.save(dataset());
        CoachPuzzleService service = service("2026-01-02T12:00:00Z");
        String id = service.list(true, 20, null, null, null).puzzles().getFirst().id();

        CoachPuzzleAttemptResponse attempt = service.attempt(id, "e2e4");

        assertTrue(attempt.correct());
        assertEquals("e2e4", attempt.bestMove());
        assertEquals(List.of("e2e4", "e7e5", "g1f3"), attempt.line());
        assertEquals(List.of("e4", "e5", "Nf3"), attempt.lineSan());
        assertEquals(1, attempt.puzzle().attempts());
        assertEquals(1, attempt.puzzle().successes());
        assertEquals(1, attempt.puzzle().intervalDays());
        assertEquals("2026-01-03", attempt.puzzle().dueDate());
        assertFalse(attempt.puzzle().due());

        // The puzzle is no longer due today.
        assertTrue(service.list(true, 20, null, null, null).puzzles().isEmpty());
        assertEquals(1, service.list(false, 20, null, null, null).total());

        // Progress survives a new service instance using the same store.
        CoachPuzzleService reopened = service("2026-01-02T13:00:00Z");
        CoachPuzzle again = reopened.list(false, 20, null, null, null).puzzles().getFirst();
        assertEquals(1, again.attempts());
        assertEquals(1, again.successes());
    }

    @Test
    void shouldResetTheStreakAndScheduleTomorrowAfterAWrongMove() {
        datasetStore.save(dataset());
        CoachPuzzleService firstDay = service("2026-01-02T12:00:00Z");
        String id = firstDay.list(true, 20, null, null, null).puzzles().getFirst().id();
        firstDay.attempt(id, "e2e4");

        CoachPuzzleService nextDay = service("2026-01-03T12:00:00Z");
        CoachPuzzleAttemptResponse wrong = nextDay.attempt(id, "d2d4");

        assertFalse(wrong.correct());
        assertEquals("e2e4", wrong.bestMove());
        assertEquals(2, wrong.puzzle().attempts());
        assertEquals(1, wrong.puzzle().successes());
        assertEquals(0, wrong.puzzle().intervalDays());
        assertEquals("2026-01-04", wrong.puzzle().dueDate());
        assertFalse(wrong.puzzle().due());
    }

    @Test
    void shouldFilterPuzzlesByDayAndOpponentRating() {
        datasetStore.save(dataset());
        CoachPuzzleService service = service("2026-01-02T12:00:00Z");

        assertEquals(1, service.list(true, 20, null, null,
                LocalDate.of(2026, 1, 1)).total());
        assertEquals(0, service.list(true, 20, null, null,
                LocalDate.of(2025, 12, 31)).total());
        assertEquals(1, service.list(true, 20, 1200, 1400, null).total());
        assertEquals(0, service.list(true, 20, 2000, 2400, null).total());
    }

    @Test
    void shouldRejectUnknownPuzzlesAndIllegalAttempts() {
        datasetStore.save(dataset());
        CoachPuzzleService service = service("2026-01-02T12:00:00Z");
        String id = service.list(true, 20, null, null, null).puzzles().getFirst().id();

        assertThrows(NoSuchElementException.class, () -> service.attempt("missing", "e2e4"));
        assertThrows(IllegalArgumentException.class, () -> service.attempt(id, "e2e5"));
        assertThrows(IllegalArgumentException.class, () -> service.attempt(id, "not-a-move"));
    }

    @Test
    void shouldOnlyBuildPuzzlesFromMistakesAndBlunders() {
        CoachGameRecord game = new CoachGameRecord(
                "https://www.chess.com/game/live/2", "alice", "WHITE", 1300, "bob", "WIN",
                "2026-01-01T10:00:00Z", "C20", "King's Pawn Game", 40, List.of(
                        flagged(9, 5, "INACCURACY", "a3", "a2a3"),
                        flagged(11, 6, "MISTAKE", "h4", "h2h4")),
                0, 60.0, CoachGameRecord.CURRENT_METRICS_VERSION);
        datasetStore.save(new CoachDataset("2026-01-02T00:00:00Z", List.of(game)));
        CoachPuzzleService service = service("2026-01-02T12:00:00Z");

        CoachPuzzlesResponse response = service.list(true, 20, null, null, null);

        assertEquals(1, response.total());
        assertEquals("MISTAKE", response.puzzles().getFirst().classification());
    }

    private CoachPuzzleService service(String now) {
        return new CoachPuzzleService(datasetStore, progressStore, engine, 12,
                Clock.fixed(Instant.parse(now), ZoneOffset.UTC), ZoneOffset.UTC);
    }

    private static CoachDataset dataset() {
        CoachGameRecord game = new CoachGameRecord(
                "https://www.chess.com/game/live/1", "alice", "WHITE", 1300, "bob", "WIN",
                "2026-01-01T10:00:00Z", "C20", "King's Pawn Game", 40, List.of(
                        flagged(21, 11, "BLUNDER", "h4", "h2h4")),
                0, 60.0, CoachGameRecord.CURRENT_METRICS_VERSION);
        return new CoachDataset("2026-01-02T00:00:00Z", List.of(game));
    }

    private static CoachFlaggedMove flagged(int ply, int moveNumber, String classification,
            String san, String uci) {
        return new CoachFlaggedMove(ply, moveNumber, "WHITE", san, uci, START_FEN, AFTER_H4,
                classification, 320, "MIDDLEGAME", "PAWN", uci.substring(2, 4),
                List.of("HANGING_PIECE"));
    }
}
