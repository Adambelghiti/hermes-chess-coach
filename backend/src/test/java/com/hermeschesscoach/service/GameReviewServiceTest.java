package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameReviewServiceTest {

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
                        advancedMoveAnalysisService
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
                MoveClassification.EXCELLENT,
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
}