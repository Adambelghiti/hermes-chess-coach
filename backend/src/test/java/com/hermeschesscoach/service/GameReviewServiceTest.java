package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class GameReviewServiceTest {

    @Test
    void shouldAnalyzeGame() throws Exception {

        PgnParsingService pgnParsingService =
                mock(PgnParsingService.class);

        StockfishService stockfishService =
                mock(StockfishService.class);

        MoveAnalysisService moveAnalysisService =
                new MoveAnalysisService();

        GameAnalysisService gameAnalysisService =
                new GameAnalysisService(
                        stockfishService,
                        moveAnalysisService
                );

        GameReviewService service =
                new GameReviewService(
                        pgnParsingService,
                        stockfishService,
                        gameAnalysisService
                );

        String pgn = "sample-pgn";

        when(pgnParsingService.getPositionHistory(pgn))
                .thenReturn(List.of("fen0", "fen1", "fen2"));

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

        GameAnalysisResponse result =
                service.analyzeGame(pgn, 10);

        // Verify the number of analyzed moves.
        assertEquals(2, result.moveCount());

        // Verify the number of board positions.
        assertEquals(3, result.positions().size());

        // Verify the first move classification.
        assertEquals(
                MoveClassification.MISTAKE,
        result.moves().getFirst().classification()
        );

        // Verify that each position is evaluated only once.
        verify(stockfishService, times(3))
                .evaluate(anyString(), eq(10));
    }
}