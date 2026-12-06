package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachCount;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachRadarMetric;
import com.hermeschesscoach.dto.CoachTrendPoint;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachInsightsServiceTest {

    private final CoachInsightsService service = new CoachInsightsService(
            Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC), ZoneOffset.UTC);

    private final CoachDataset dataset = new CoachDataset("2026-01-01T00:00:00Z", List.of(
            game("2026-01-01T10:00:00Z", "https://chess.com/game/1", "alice", "WHITE", 1200,
                    "C20", "King's Pawn Game", 30, 2, 45.0,
                    flagged(3, 2, "WHITE", "Qh5", "MISTAKE", "OPENING", "QUEEN", "h5",
                            List.of("QUEEN_EARLY")),
                    flagged(21, 11, "WHITE", "Nf3", "BLUNDER", "MIDDLEGAME", "KNIGHT", "f3",
                            List.of("HANGING_PIECE"))),
            game("2026-01-01T18:00:00Z", "https://chess.com/game/2", "bob", "BLACK", 1800,
                    "D00", "Queen's Pawn Game", 40, 1, 80.0,
                    flagged(6, 3, "BLACK", "d5", "BLUNDER", "OPENING", "PAWN", "d5",
                            List.of("MISSED_CAPTURE")))
    ));

    @Test
    void shouldAggregateOnlyTheDefaultDayAndBuildItsDailyReport() {
        CoachInsightsResponse result = service.build(dataset, List.of("alice", "bob"), null, null);

        assertEquals("2026-01-01", result.date());
        assertEquals(List.of("alice", "bob"), result.accounts());
        assertEquals(2, result.games());
        assertEquals(3, result.flaggedMoves());
        assertEquals(2, result.openings().size());

        CoachDailySummary daily = result.daily();
        assertEquals("2026-01-01", daily.date());
        assertEquals(2, daily.games());
        assertEquals(1, daily.mistakes());
        assertEquals(2, daily.blunders());
        assertEquals(3, daily.brilliantMoves());
        assertEquals(62.5, daily.averageCentipawnLoss(), 0.001);
        assertEquals("https://chess.com/game/2", daily.worstGame().url());
        assertEquals(1800, daily.worstGame().opponentRating());
        assertEquals(80.0, daily.worstGame().averageCentipawnLoss(), 0.001);
        assertEquals(1, daily.worstGame().blunders());

        Map<String, CoachCount> pieces = byKey(result.pieces());
        assertEquals(1, pieces.get("QUEEN").count());
        assertEquals(1, pieces.get("KNIGHT").count());
        assertEquals(1, pieces.get("PAWN").count());

        Map<String, CoachCount> patterns = byKey(result.patterns());
        assertEquals(1, patterns.get("QUEEN_EARLY").count());
        assertEquals(1, patterns.get("HANGING_PIECE").count());
        assertEquals(1, patterns.get("MISSED_CAPTURE").count());

        Map<String, CoachCount> moveNumbers = byKey(result.moveNumbers());
        assertEquals(2, moveNumbers.get("1-10").count());
        assertEquals(1, moveNumbers.get("11-20").count());

        assertEquals(1, result.phases().stream()
                .filter(phase -> phase.phase().equals("OPENING"))
                .findFirst().orElseThrow().white());
        assertEquals(1, result.phases().stream()
                .filter(phase -> phase.phase().equals("OPENING"))
                .findFirst().orElseThrow().black());
    }

    @Test
    void shouldBuildARadarOfTheAccountsRecurringWeaknesses() {
        CoachInsightsResponse result = service.build(dataset, List.of("alice", "bob"), null, null);

        Map<String, CoachRadarMetric> radar = result.radar().stream()
                .collect(Collectors.toMap(CoachRadarMetric::key, Function.identity()));

        assertEquals(7, radar.size());
        assertEquals(2, radar.get("OPENING").count());
        assertEquals(67, radar.get("OPENING").value());
        assertEquals(1, radar.get("MIDDLEGAME").count());
        assertEquals(33, radar.get("MIDDLEGAME").value());
        assertEquals(0, radar.get("ENDGAME").count());
        assertEquals(2, radar.get("TACTICS").count());
        assertEquals(67, radar.get("TACTICS").value());
        assertEquals(2, radar.get("KING_SIDE").count());
        assertEquals(1, radar.get("QUEEN_SIDE").count());
        assertEquals(0, radar.get("PAWN_ENDGAME").count());
    }

    @Test
    void shouldFilterByOpponentRatingAndKeepTheDailyReportInSync() {
        CoachInsightsResponse result = service.build(dataset, List.of("alice", "bob"), 1500, 2000);

        assertEquals(1, result.games());
        assertEquals(1, result.flaggedMoves());
        assertEquals("D00", result.openings().getFirst().eco());
        assertEquals(1, result.daily().games());
        assertEquals(1, result.daily().brilliantMoves());
        assertEquals(80.0, result.daily().averageCentipawnLoss(), 0.001);
        assertEquals("https://chess.com/game/2", result.daily().worstGame().url());
        assertEquals(0, result.phases().stream()
                .filter(phase -> phase.phase().equals("OPENING"))
                .findFirst().orElseThrow().white());
        assertEquals(1, result.phases().stream()
                .filter(phase -> phase.phase().equals("OPENING"))
                .findFirst().orElseThrow().black());
    }

    @Test
    void shouldSelectAnExplicitDate() {
        CoachDataset twoDays = new CoachDataset("2026-01-04T00:00:00Z", List.of(
                game("2026-01-02T10:00:00Z", "https://chess.com/game/new", "alice", "WHITE",
                        1200, "C20", "King's Pawn Game", 20, 0, 30.0,
                        flagged(3, 2, "WHITE", "Qh5", "MISTAKE", "OPENING", "QUEEN", "h5",
                                List.of("QUEEN_EARLY"))),
                game("2025-12-31T10:00:00Z", "https://chess.com/game/old", "alice", "WHITE",
                        900, "B00", "Old Opening", 18, 0, 90.0,
                        flagged(5, 3, "WHITE", "e5", "BLUNDER", "OPENING", "PAWN", "e5",
                                List.of("MISSED_CAPTURE")))));

        CoachInsightsResponse result = service.build(
                twoDays, List.of("alice"), null, null, LocalDate.of(2025, 12, 31));

        assertEquals("2025-12-31", result.date());
        assertEquals(1, result.games());
        assertEquals(1, result.flaggedMoves());
        assertEquals("https://chess.com/game/old", result.daily().worstGame().url());
        assertEquals(90.0, result.daily().averageCentipawnLoss(), 0.001);
    }

    @Test
    void shouldAlwaysReturnAllSixtyFourSquaresForAHeatmap() {
        CoachInsightsResponse result = service.build(dataset, List.of("alice", "bob"), null, null);

        assertEquals(64, result.squares().size());
        Map<String, CoachCount> squares = byKey(result.squares());
        assertEquals(1, squares.get("h5").count());
        assertEquals(1, squares.get("f3").count());
        assertEquals(1, squares.get("d5").count());
        assertEquals(0, squares.get("a1").count());
    }

    @Test
    void shouldReturnAnEmptyDailyReportWhenThereAreNoGames() {
        CoachInsightsResponse result = service.build(CoachDataset.empty(), List.of("alice"), null, null);

        assertEquals("2026-01-01", result.date());
        assertEquals(0, result.games());
        assertEquals(0, result.flaggedMoves());
        assertEquals(0, result.daily().games());
        assertEquals(0, result.daily().brilliantMoves());
        assertNull(result.daily().averageCentipawnLoss());
        assertNull(result.daily().worstGame());
        assertTrue(result.openings().isEmpty());
        assertEquals(7, result.radar().size());
        assertTrue(result.radar().stream().allMatch(metric -> metric.value() == 0));
        assertEquals(64, result.squares().size());
        assertEquals(3, result.phases().size());
    }

    @Test
    void shouldBuildAMultiDayTrendAndABaselineRadarThatIgnoresTheSelectedDay() {
        CoachDataset multiDay = new CoachDataset("2026-01-05T00:00:00Z", List.of(
                game("2025-12-30T10:00:00Z", "https://chess.com/game/dec30", "alice", "WHITE",
                        1200, "C20", "King's Pawn Game", 40, 1, 40.0,
                        flagged(3, 2, "WHITE", "Qh5", "MISTAKE", "OPENING", "QUEEN", "h5",
                                List.of("QUEEN_EARLY")),
                        flagged(7, 4, "WHITE", "Qxf7", "BLUNDER", "OPENING", "QUEEN", "f7",
                                List.of("HANGING_PIECE"))),
                game("2025-12-31T10:00:00Z", "https://chess.com/game/dec31", "alice", "WHITE",
                        1300, "D00", "Queen's Pawn Game", 60, 0, 80.0,
                        flagged(21, 11, "WHITE", "Nf3", "MISTAKE", "MIDDLEGAME", "KNIGHT", "f3",
                                List.of("FORK"))),
                game("2026-01-01T10:00:00Z", "https://chess.com/game/jan1", "alice", "WHITE",
                        1400, "C20", "King's Pawn Game", 40, 2, 50.0,
                        flagged(11, 6, "WHITE", "Qh5", "MISTAKE", "OPENING", "QUEEN", "h5",
                                List.of("QUEEN_EARLY"))),
                // Outside the trend window (after the selected day): must not leak in.
                game("2026-01-02T10:00:00Z", "https://chess.com/game/jan2", "alice", "WHITE",
                        1500, "D00", "Queen's Pawn Game", 20, 0, 500.0,
                        flagged(5, 3, "WHITE", "Nf3", "BLUNDER", "OPENING", "KNIGHT", "f3",
                                List.of("HANGING_PIECE")))));

        CoachInsightsResponse result = service.build(multiDay, List.of("alice"), null, null);

        assertEquals("2026-01-01", result.date());
        assertEquals(30, result.trendDays());
        assertEquals(30, result.trend().size());
        assertEquals("2025-12-03", result.trend().getFirst().date());

        CoachTrendPoint today = result.trend().getLast();
        assertEquals("2026-01-01", today.date());
        assertEquals(1, today.games());
        assertEquals(1, today.mistakes());
        assertEquals(0, today.blunders());
        assertEquals(2, today.brilliantMoves());
        assertEquals(50.0, today.averageCentipawnLoss(), 0.001);
        assertEquals(2.5, today.mistakesPer100Moves(), 0.001);

        CoachTrendPoint emptyDay = result.trend().stream()
                .filter(point -> point.date().equals("2025-12-29"))
                .findFirst().orElseThrow();
        assertEquals(0, emptyDay.games());
        assertNull(emptyDay.averageCentipawnLoss());
        assertNull(emptyDay.mistakesPer100Moves());

        Map<String, CoachRadarMetric> baseline = result.baselineRadar().stream()
                .collect(Collectors.toMap(CoachRadarMetric::key, Function.identity()));
        assertEquals(7, baseline.size());
        assertEquals(2, baseline.get("OPENING").count());
        assertEquals(67, baseline.get("OPENING").value());
        assertEquals(1, baseline.get("MIDDLEGAME").count());
        assertEquals(33, baseline.get("MIDDLEGAME").value());

        Map<String, CoachRadarMetric> todayRadar = result.radar().stream()
                .collect(Collectors.toMap(CoachRadarMetric::key, Function.identity()));
        assertEquals(100, todayRadar.get("OPENING").value());
    }

    @Test
    void shouldSupportAConfigurableSevenDayTrendWindow() {
        CoachInsightsResponse result = service.build(
                dataset, List.of("alice", "bob"), null, null,
                LocalDate.of(2026, 1, 1), 7);

        assertEquals(7, result.trendDays());
        assertEquals(7, result.trend().size());
        assertEquals("2025-12-26", result.trend().getFirst().date());
        assertEquals("2026-01-01", result.trend().getLast().date());
    }

    @Test
    void shouldApplyTheRatingFilterToTheTrendAndBaseline() {
        CoachInsightsResponse result = service.build(dataset, List.of("alice", "bob"), 1500, 2000);

        assertEquals(1, result.trend().getLast().games());
        assertEquals(80.0, result.trend().getLast().averageCentipawnLoss(), 0.001);
        assertEquals(0, result.baselineRadar().stream()
                .mapToInt(CoachRadarMetric::count).sum());
    }

    @Test
    void shouldReportOpeningResultsByColourOverTheWindow() {
        CoachDataset window = new CoachDataset("2026-01-02T00:00:00Z", List.of(
                new CoachGameRecord("https://chess.com/1", "alice", "WHITE", 1200, "a", "WIN",
                        "2026-01-01T10:00:00Z", "C20", "King's Pawn Game", 40,
                        List.of(flagged(1, 1, "WHITE", "Qh5", "MISTAKE", "OPENING", "QUEEN", "h5",
                                List.of("QUEEN_EARLY"))),
                        0, 30.0, CoachGameRecord.CURRENT_METRICS_VERSION, "blitz", List.of()),
                new CoachGameRecord("https://chess.com/2", "alice", "WHITE", 1300, "b", "checkmated",
                        "2026-01-01T11:00:00Z", "C20", "King's Pawn Game", 40,
                        List.of(flagged(2, 1, "WHITE", "Qh5", "BLUNDER", "OPENING", "QUEEN", "h5",
                                List.of("HANGING_PIECE"))),
                        0, 50.0, CoachGameRecord.CURRENT_METRICS_VERSION, "blitz", List.of()),
                new CoachGameRecord("https://chess.com/3", "alice", "BLACK", 1500, "c", "agreed",
                        "2025-12-31T10:00:00Z", "D00", "Queen's Pawn Game", 20,
                        List.of(), 0, 40.0, CoachGameRecord.CURRENT_METRICS_VERSION, "rapid",
                        List.of())));

        CoachInsightsResponse result = service.build(window, List.of("alice"), null, null);

        assertEquals(2, result.repertoire().size());
        var white = result.repertoire().stream()
                .filter(report -> report.eco().equals("C20")).findFirst().orElseThrow();
        assertEquals("WHITE", white.color());
        assertEquals(2, white.games());
        assertEquals(1, white.wins());
        assertEquals(1, white.losses());
        assertEquals(50.0, white.winRate(), 0.001);
        assertEquals(40.0, white.averageCpl(), 0.001);
        assertEquals(2, white.mistakes() + white.blunders());
        assertEquals(2.5, white.mistakesPer100Moves(), 0.001);

        var black = result.repertoire().stream()
                .filter(report -> report.eco().equals("D00")).findFirst().orElseThrow();
        assertEquals("BLACK", black.color());
        assertEquals(1, black.draws());
        assertEquals(0.0, black.winRate(), 0.001);
    }

    @Test
    void shouldSplitByTimeClassAndFlagTiltAfterThreeLosses() {
        CoachDataset window = new CoachDataset("2026-01-02T00:00:00Z", List.of(
                timedGame("2026-01-01T10:00:00Z", "https://chess.com/1", "WIN", 0),
                timedGame("2026-01-01T10:10:00Z", "https://chess.com/2", "checkmated", 1),
                timedGame("2026-01-01T10:20:00Z", "https://chess.com/3", "resigned", 1),
                timedGame("2026-01-01T10:30:00Z", "https://chess.com/4", "timeout", 1),
                timedGame("2026-01-01T10:40:00Z", "https://chess.com/5", "checkmated", 4),
                timedGame("2026-01-01T10:50:00Z", "https://chess.com/6", "WIN", 0)));

        CoachInsightsResponse result = service.build(window, List.of("alice"), null, null);
        var sessions = result.sessions();

        assertEquals(1, sessions.sessions());
        assertEquals(50.0, sessions.averageSessionMinutes(), 0.001);
        assertEquals(4, sessions.longestLossStreak());
        assertEquals(1, sessions.timeClasses().size());
        assertEquals("blitz", sessions.timeClasses().getFirst().timeClass());
        assertEquals(6, sessions.timeClasses().getFirst().games());
        assertEquals(33.3, sessions.timeClasses().getFirst().winRate(), 0.001);
        assertEquals(6, sessions.timeOfDay().stream()
                .filter(bucket -> bucket.key().equals("06-11"))
                .findFirst().orElseThrow().count());
        assertEquals(5.0, sessions.blunderRateAfterThreeLosses(), 0.001);
        assertEquals(2.9, sessions.overallBlunderRate(), 0.001);
        assertTrue(sessions.insight().contains("after three losses"));
    }

    private static CoachGameRecord timedGame(String playedAt, String url, String result,
            int blunders) {
        List<CoachFlaggedMove> flagged = new ArrayList<>();
        for (int index = 0; index < blunders; index++) {
            flagged.add(flagged(index + 1, index + 1, "WHITE", "Qh5", "BLUNDER",
                    "OPENING", "QUEEN", "h5", List.of("HANGING_PIECE")));
        }
        return new CoachGameRecord(url, "alice", "WHITE", 1200, "opponent", result,
                playedAt, "C20", "King's Pawn Game", 40, flagged, 0, 40.0,
                CoachGameRecord.CURRENT_METRICS_VERSION, "blitz", List.of());
    }

    private static CoachGameRecord game(String playedAt, String url, String account, String color,
            int opponentRating, String eco, String opening, int moveCount, int brilliantMoves,
            double averageCpl, CoachFlaggedMove... flagged) {
        return new CoachGameRecord(url, account, color, opponentRating, "opponent", "WIN",
                playedAt, eco, opening, moveCount, List.of(flagged), brilliantMoves,
                averageCpl, CoachGameRecord.CURRENT_METRICS_VERSION);
    }

    private static CoachFlaggedMove flagged(int ply, int moveNumber, String color, String san,
            String classification, String phase, String piece, String square, List<String> patterns) {
        return new CoachFlaggedMove(ply, moveNumber, color, san, "a1a2", "before", "after",
                classification, 120, phase, piece, square, patterns);
    }

    private static Map<String, CoachCount> byKey(List<CoachCount> counts) {
        return counts.stream().collect(Collectors.toMap(CoachCount::key, Function.identity()));
    }
}
