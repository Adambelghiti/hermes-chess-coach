package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.AnalyzedMoveResponse;
import com.hermeschesscoach.dto.ChessArchivesResponse;
import com.hermeschesscoach.dto.ChessGamePlayer;
import com.hermeschesscoach.dto.ChessGameResponse;
import com.hermeschesscoach.dto.ChessMonthlyGamesResponse;
import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CoachIngestionServiceTest {

    private static final String START_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static final String AFTER_E4 =
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1";
    private static final long PREVIOUS_DAY = 1_767_225_600L; // 2026-01-01T00:00:00Z
    private static final long NEXT_DAY = 1_767_312_000L;     // 2026-01-02T00:00:00Z

    @TempDir
    Path directory;

    private final Clock clock = Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC);
    private final ZoneId zone = ZoneOffset.UTC;

    @Test
    void shouldImportOnlyThePreviousDayAndRecordDailyMetrics() throws Exception {
        ChessComService chessCom = mock(ChessComService.class);
        GameReviewService reviews = mock(GameReviewService.class);
        CoachPatternService patterns = mock(CoachPatternService.class);
        CoachStore store = new CoachStore(directory.toString());
        CoachAccountService accounts = new CoachAccountService("alice");

        ChessGameResponse yesterday = game("https://www.chess.com/game/live/1", PREVIOUS_DAY);
        ChessGameResponse today = game("https://www.chess.com/game/live/2", NEXT_DAY);

        when(chessCom.getArchives("alice")).thenReturn(new ChessArchivesResponse(List.of(
                "https://api.chess.com/pub/player/alice/games/2026/01")));
        when(chessCom.getMonthlyGames("alice", 2026, 1))
                .thenReturn(new ChessMonthlyGamesResponse(List.of(today, yesterday)));
        when(reviews.analyzeGame(anyString(), eq(12))).thenReturn(review());
        when(patterns.detect(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of("HANGING_PIECE"));

        CoachIngestionService service = new CoachIngestionService(
                chessCom, reviews, accounts, store, patterns, 50, 12, clock, zone);

        service.start();
        CoachRefreshStatus status = await(service);
        assertEquals("SUCCEEDED", status.state(), status.message());
        assertEquals(1, status.completed());

        CoachDataset saved = store.load();
        assertEquals(1, saved.games().size());
        CoachGameRecord record = saved.games().getFirst();
        assertEquals("https://www.chess.com/game/live/1", record.url());
        assertEquals("alice", record.account());
        assertEquals("WHITE", record.color());
        assertEquals(1300, record.opponentRating());
        assertEquals("bob", record.opponent());
        assertEquals("win", record.result());
        assertEquals("2026-01-01T00:00:00Z", record.playedAt());
        assertEquals("C20", record.eco());
        assertEquals("King's Pawn Game", record.opening());
        assertEquals(4, record.moveCount());

        // Only the coached account's mistake is stored; the brilliant is a metric.
        assertEquals(1, record.flaggedMoves().size());
        CoachFlaggedMove flagged = record.flaggedMoves().getFirst();
        assertEquals("WHITE", flagged.color());
        assertEquals("Nf3", flagged.san());
        assertEquals("g1f3", flagged.uci());
        assertEquals("BLUNDER", flagged.classification());
        assertEquals(320, flagged.centipawnLoss());
        assertEquals("OPENING", flagged.phase());
        assertEquals("KNIGHT", flagged.piece());
        assertEquals("f3", flagged.square());
        assertEquals(List.of("HANGING_PIECE"), flagged.patterns());

        assertEquals(1, record.brilliantMoves());
        assertEquals(160.0, record.averageCentipawnLoss(), 0.001);
        assertEquals(CoachGameRecord.CURRENT_METRICS_VERSION, record.metricsVersion());

        // A second refresh sees the cached URL and does not re-analyse it.
        service.start();
        assertEquals("SUCCEEDED", await(service).state());
        verify(reviews, times(1)).analyzeGame(anyString(), eq(12));
        assertEquals(1, store.load().games().size());
    }

    @Test
    void shouldReanalyseCachedGamesWrittenBeforeDailyMetricsExisted() throws Exception {
        ChessComService chessCom = mock(ChessComService.class);
        GameReviewService reviews = mock(GameReviewService.class);
        CoachPatternService patterns = mock(CoachPatternService.class);
        CoachStore store = new CoachStore(directory.toString());
        CoachAccountService accounts = new CoachAccountService("alice");

        ChessGameResponse yesterday = game("https://www.chess.com/game/live/1", PREVIOUS_DAY);
        when(chessCom.getArchives("alice")).thenReturn(new ChessArchivesResponse(List.of(
                "https://api.chess.com/pub/player/alice/games/2026/01")));
        when(chessCom.getMonthlyGames("alice", 2026, 1))
                .thenReturn(new ChessMonthlyGamesResponse(List.of(yesterday)));
        when(reviews.analyzeGame(anyString(), eq(12))).thenReturn(review());
        when(patterns.detect(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of("HANGING_PIECE"));

        CoachGameRecord stale = new CoachGameRecord(
                yesterday.url(), "alice", "WHITE", 1300, "bob", "win",
                "2026-01-01T00:00:00Z", "C20", "King's Pawn Game", 2, List.of());
        store.save(new CoachDataset("2026-01-01T00:00:00Z", List.of(stale)));

        CoachIngestionService service = new CoachIngestionService(
                chessCom, reviews, accounts, store, patterns, 50, 12, clock, zone);

        service.start();
        assertEquals("SUCCEEDED", await(service).state());

        verify(reviews, times(1)).analyzeGame(anyString(), eq(12));
        CoachGameRecord refreshed = store.load().games().getFirst();
        assertEquals(1, refreshed.brilliantMoves());
        assertEquals(160.0, refreshed.averageCentipawnLoss(), 0.001);
        assertEquals(CoachGameRecord.CURRENT_METRICS_VERSION, refreshed.metricsVersion());
        assertEquals(1, refreshed.flaggedMoves().size());
    }

    @Test
    void shouldUseTheConfiguredTimeZoneForThePreviousDayBoundary() {
        CoachInsightsService insights = new CoachInsightsService(
                clock, ZoneId.of("Europe/Paris"));

        CoachGameRecord lateUtc = new CoachGameRecord(
                "https://www.chess.com/game/live/late", "alice", "WHITE", 1300, "bob", "win",
                "2026-01-01T23:30:00Z", "C20", "King's Pawn Game", 20, List.of(),
                0, 20.0, CoachGameRecord.CURRENT_METRICS_VERSION);
        CoachGameRecord lateParis = new CoachGameRecord(
                "https://www.chess.com/game/live/paris", "alice", "WHITE", 1300, "bob", "win",
                "2025-12-31T23:30:00Z", "C20", "King's Pawn Game", 20, List.of(),
                0, 40.0, CoachGameRecord.CURRENT_METRICS_VERSION);

        var result = insights.build(
                new CoachDataset("2026-01-02T00:00:00Z", List.of(lateUtc, lateParis)),
                List.of("alice"), null, null);

        assertEquals("2026-01-01", result.date());
        assertEquals(1, result.games());
        assertEquals("https://www.chess.com/game/live/paris", result.daily().worstGame().url());
    }

    @Test
    void shouldPublishACompletionEventAfterASuccessfulRefresh() throws Exception {
        ChessComService chessCom = mock(ChessComService.class);
        GameReviewService reviews = mock(GameReviewService.class);
        CoachPatternService patterns = mock(CoachPatternService.class);
        CoachStore store = new CoachStore(directory.toString());
        CoachAccountService accounts = new CoachAccountService("alice");
        List<CoachRefreshCompletedEvent> events = new ArrayList<>();

        ChessGameResponse yesterday = game("https://www.chess.com/game/live/1", PREVIOUS_DAY);
        when(chessCom.getArchives("alice")).thenReturn(new ChessArchivesResponse(List.of(
                "https://api.chess.com/pub/player/alice/games/2026/01")));
        when(chessCom.getMonthlyGames("alice", 2026, 1))
                .thenReturn(new ChessMonthlyGamesResponse(List.of(yesterday)));
        when(reviews.analyzeGame(anyString(), eq(12))).thenReturn(review());
        when(patterns.detect(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of("HANGING_PIECE"));

        CoachIngestionService service = new CoachIngestionService(
                chessCom, reviews, accounts, store, patterns, 50, 12, clock, zone,
                event -> events.add((CoachRefreshCompletedEvent) event));

        service.start();
        assertEquals("SUCCEEDED", await(service).state());

        assertEquals(1, events.size());
        assertEquals("SUCCEEDED", events.getFirst().status().state());
        assertEquals(1, events.getFirst().dataset().games().size());
        assertEquals("2026-01-01", events.getFirst().date().toString());
    }

    @Test
    void shouldKeepTheRefreshSuccessfulWhenACompletionListenerThrows() throws Exception {
        ChessComService chessCom = mock(ChessComService.class);
        GameReviewService reviews = mock(GameReviewService.class);
        CoachPatternService patterns = mock(CoachPatternService.class);
        CoachStore store = new CoachStore(directory.toString());
        CoachAccountService accounts = new CoachAccountService("alice");

        ChessGameResponse yesterday = game("https://www.chess.com/game/live/1", PREVIOUS_DAY);
        when(chessCom.getArchives("alice")).thenReturn(new ChessArchivesResponse(List.of(
                "https://api.chess.com/pub/player/alice/games/2026/01")));
        when(chessCom.getMonthlyGames("alice", 2026, 1))
                .thenReturn(new ChessMonthlyGamesResponse(List.of(yesterday)));
        when(reviews.analyzeGame(anyString(), eq(12))).thenReturn(review());
        when(patterns.detect(anyString(), anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of("HANGING_PIECE"));

        CoachIngestionService service = new CoachIngestionService(
                chessCom, reviews, accounts, store, patterns, 50, 12, clock, zone,
                event -> {
                    throw new IllegalStateException("notification channel exploded");
                });

        service.start();
        CoachRefreshStatus status = await(service);
        // Let the worker finish its catch block before reading the final state.
        Thread.sleep(100);
        status = service.status();

        assertEquals("SUCCEEDED", status.state(), status.message());
        assertEquals(1, store.load().games().size());
    }

    private static CoachRefreshStatus await(CoachIngestionService service)
            throws InterruptedException {
        for (int attempt = 0; attempt < 500; attempt++) {
            CoachRefreshStatus status = service.status();
            if (!"RUNNING".equals(status.state())) {
                return status;
            }
            Thread.sleep(10);
        }
        return service.status();
    }

    private static ChessGameResponse game(String url, long endTime) {
        return new ChessGameResponse(
                url,
                pgn(),
                "blitz",
                endTime,
                new ChessGamePlayer("alice", 1500, "win"),
                new ChessGamePlayer("bob", 1300, "checkmated"));
    }

    private static GameAnalysisResponse review() {
        PlayedMove brilliant = new PlayedMove(
                1, 1, "WHITE", "alice", 1500, "e2e4", "e4", START_FEN, AFTER_E4);
        PlayedMove reply = new PlayedMove(
                2, 1, "BLACK", "bob", 1300, "e7e5", "e5", AFTER_E4, AFTER_E4);
        PlayedMove blunder = new PlayedMove(
                3, 2, "WHITE", "alice", 1500, "g1f3", "Nf3", START_FEN, AFTER_E4);
        PlayedMove replyTwo = new PlayedMove(
                4, 2, "BLACK", "bob", 1300, "b8c6", "Nc6", AFTER_E4, AFTER_E4);

        return new GameAnalysisResponse(
                4,
                List.of(START_FEN, AFTER_E4, AFTER_E4, AFTER_E4, AFTER_E4),
                List.of(
                        new AnalyzedMoveResponse(brilliant, analysis(0, MoveClassification.BRILLIANT)),
                        new AnalyzedMoveResponse(reply, analysis(10, MoveClassification.GOOD)),
                        new AnalyzedMoveResponse(blunder, analysis(320, MoveClassification.BLUNDER)),
                        new AnalyzedMoveResponse(replyTwo, analysis(5, MoveClassification.GOOD))));
    }

    private static MoveAnalysisResponse analysis(int loss, MoveClassification classification) {
        return new MoveAnalysisResponse(
                "e2e4", 20, 20 - loss, null, null, loss,
                0.5, 0.5, 0.0, classification);
    }

    private static String pgn() {
        return """
            [Event "Live Chess"]
            [ECO "C20"]
            [Opening "King's Pawn Game"]
            [White "alice"]
            [Black "bob"]
            [Result "1-0"]

            1. e4 e5 2. Nf3 Nc6 1-0
            """;
    }
}
