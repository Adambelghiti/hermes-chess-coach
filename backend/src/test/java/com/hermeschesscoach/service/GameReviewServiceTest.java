package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameReviewServiceTest {

    @Test
    void shouldReuseIdenticalPositionsWithinReviewEvenWhenEvaluationIsMissing() throws Exception {
        PgnParsingService parser = mock(PgnParsingService.class);
        StockfishService engine = mock(StockfishService.class);
        when(parser.getPlayedMoves("repeat")).thenReturn(List.of(
                new PlayedMove(1, 1, "WHITE", "Alice", null, "e2e4", "e4", "same", "other"),
                new PlayedMove(2, 1, "BLACK", "Bob", null, "e7e5", "e5", "other", "same")));
        GameReviewService service = new GameReviewService(parser, engine, mock(GameAnalysisService.class),
                mock(AdvancedMoveAnalysisService.class), new GameStatisticsService());
        assertEquals(2, service.analyzeGame("repeat", 12).moveCount());
        verify(engine, times(1)).evaluate("same", 12);
        verify(engine, times(1)).evaluate("other", 12);
    }

    @Test
    void shouldAnalyzeGame() throws Exception {

        PgnParsingService pgnParsingService =
                mock(PgnParsingService.class);

        StockfishService stockfishService =
                mock(StockfishService.class);

        SacrificeDetectionService sacrificeService =
                mock(SacrificeDetectionService.class);

        ExpectedPointsService expectedPointsService =
                new ExpectedPointsService();

        GameAnalysisService gameAnalysisService =
                new GameAnalysisService(
                        stockfishService,
                        new MoveAnalysisService(),
                        expectedPointsService
                );

        BrilliantMoveService brilliantMoveService =
                new BrilliantMoveService(
                        expectedPointsService,
                        new MaterialEvaluationService()
                );

        AdvancedMoveAnalysisService advancedMoveAnalysisService =
                new AdvancedMoveAnalysisService(
                        stockfishService,
                        sacrificeService,
                        brilliantMoveService
                );

        GameReviewService service =
                new GameReviewService(
                        pgnParsingService,
                        stockfishService,
                        gameAnalysisService,
                        advancedMoveAnalysisService,
                        new GameStatisticsService()
                );

        String pgn = "sample-pgn";

        when(pgnParsingService.getPlayedMoves(pgn))
                .thenReturn(List.of(
                        new PlayedMove(
                                1, 1, "WHITE", "Player1",
                                1500, "e2e4", "e4",
                                "fen0", "fen1"
                        ),
                        new PlayedMove(
                                2, 1, "BLACK", "Player2",
                                1650, "e7e5", "e5",
                                "fen1", "fen2"
                        )
                ));

        when(stockfishService.evaluate("fen0", 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "e2e4", 50, null, 10
                ));

        when(stockfishService.evaluate("fen1", 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "e7e5", 120, null, 10
                ));

        when(stockfishService.evaluate("fen2", 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "g1f3", -100, null, 10
                ));

        when(sacrificeService.detectSacrifices(any(PlayedMove.class)))
                .thenReturn(List.of());

        GameAnalysisResponse result =
                service.analyzeGame(pgn, 10);

        assertEquals(2, result.moveCount());
        assertEquals(3, result.positions().size());
        assertEquals(2, result.moves().size());
        assertEquals(1, result.statistics().white().moveCount());
        assertEquals(1, result.statistics().black().moveCount());
        assertEquals(170.0, result.statistics().white().averageCentipawnLoss());
        assertEquals(20.0, result.statistics().black().averageCentipawnLoss());
        assertEquals(1, result.statistics().white().classificationCounts().get(MoveClassification.MISTAKE));
        assertEquals(1, result.statistics().black().classificationCounts().get(MoveClassification.BEST));
        assertEquals(result.moves().getFirst().analysis().expectedPointsLoss(),
                result.statistics().white().averageExpectedPointsLoss());

        assertEquals(
                MoveClassification.MISTAKE,
                result.moves().getFirst().analysis().classification()
        );

        assertEquals(
                170,
                result.moves().getFirst().analysis().centipawnLoss()
        );

        assertEquals(
                20,
                result.moves().getLast().analysis().centipawnLoss()
        );

        assertEquals(
                MoveClassification.BEST,
                result.moves().getLast().analysis().classification()
        );

        assertEquals(
                "e4",
                result.moves().getFirst().move().san()
        );

        assertEquals(
                1500,
                result.moves().getFirst().move().playerRating()
        );

        verify(stockfishService).evaluate("fen0", 10);
        verify(stockfishService).evaluate("fen1", 10);
        verify(stockfishService).evaluate("fen2", 10);

        verify(stockfishService, never())
                .evaluateMultiPv(anyString(), anyInt(), anyInt());
    }
    @Test
    void shouldReturnEmptyStatisticsWithoutEvaluatingEmptyGame() throws Exception {
        PgnParsingService parser = mock(PgnParsingService.class);
        StockfishService engine = mock(StockfishService.class);
        when(parser.getPlayedMoves("empty")).thenReturn(List.of());
        when(parser.getPositionHistory("empty")).thenReturn(List.of("initial"));
        GameReviewService service = new GameReviewService(parser, engine,
                mock(GameAnalysisService.class), mock(AdvancedMoveAnalysisService.class),
                new GameStatisticsService());

        GameAnalysisResponse result = service.analyzeGame("empty", 10);

        assertEquals(0, result.moveCount());
        assertEquals(List.of("initial"), result.positions());
        assertTrue(result.moves().isEmpty());
        assertEquals(0, result.statistics().white().moveCount());
        assertEquals(0, result.statistics().black().moveCount());
        assertNull(result.statistics().white().averageCentipawnLoss());
        assertNull(result.statistics().black().averageExpectedPointsLoss());
        verifyNoInteractions(engine);
    }

    @Test
    void shouldKeepMovesWithMissingEvaluationsWithoutInventingLosses() throws Exception {
        PgnParsingService parser = mock(PgnParsingService.class);
        StockfishService engine = mock(StockfishService.class);
        AdvancedMoveAnalysisService advanced = mock(AdvancedMoveAnalysisService.class);
        when(parser.getPlayedMoves("missing")).thenReturn(List.of(
                new PlayedMove(1, 1, "WHITE", "Alice", 1500, "e2e4", "e4", "f0", "f1"),
                new PlayedMove(2, 1, "BLACK", "Bob", 1600, "e7e5", "e5", "f1", "f2"),
                new PlayedMove(3, 2, "WHITE", "Alice", 1500, "g1f3", "Nf3", "f2", "f3")
        ));
        when(engine.evaluate("f0", 10)).thenReturn(new StockfishEvaluationResponse("e2e4", 0, null, 10));
        // f1 is a null engine response; f2 has neither a cp nor a mate score.
        when(engine.evaluate("f2", 10)).thenReturn(new StockfishEvaluationResponse(null, null, null, 10));
        when(engine.evaluate("f3", 10)).thenReturn(new StockfishEvaluationResponse(null, 0, null, 10));
        GameReviewService service = new GameReviewService(parser, engine,
                new GameAnalysisService(engine, new MoveAnalysisService(), new ExpectedPointsService()),
                advanced, new GameStatisticsService());

        GameAnalysisResponse result = service.analyzeGame("missing", 10);

        assertEquals(3, result.moveCount());
        assertEquals(4, result.positions().size());
        assertTrue(result.moves().stream().allMatch(move -> move.analysis() == null));
        assertEquals(2, result.statistics().white().moveCount());
        assertEquals(1, result.statistics().black().moveCount());
        assertNull(result.statistics().white().averageCentipawnLoss());
        assertNull(result.statistics().black().averageExpectedPointsLoss());
        assertEquals(0, result.statistics().white().expectedPointsLossCount());
        verifyNoInteractions(advanced);
    }
}
