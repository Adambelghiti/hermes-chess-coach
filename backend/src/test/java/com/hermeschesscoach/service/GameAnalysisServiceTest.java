package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

class GameAnalysisServiceTest {

    @Test
    void shouldAnalyzeMove() throws Exception {

        StockfishService stockfishService =
                mock(StockfishService.class);

        MoveAnalysisService moveAnalysisService =
                new MoveAnalysisService();

        GameAnalysisService service =
                new GameAnalysisService(
                        stockfishService,
                        moveAnalysisService,
                        new ExpectedPointsService()
                );

        String beforeFen = "before-position";
        String afterFen = "after-position";

        // Simulate the engine evaluations.
        when(stockfishService.evaluate(beforeFen, 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "e2e4", 50, null, 10
                ));

        when(stockfishService.evaluate(afterFen, 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "e7e5", 120, null, 10
                ));

        MoveAnalysisResponse result =
                service.analyzeMove(beforeFen, afterFen, 10);

        assertEquals("e2e4", result.bestMove());
        assertEquals(50, result.beforeEvaluation());
        assertEquals(120, result.afterEvaluation());
        assertEquals(170, result.centipawnLoss());
        assertEquals(MoveClassification.MISTAKE,
                result.classification());

        // Verify that both positions were evaluated.
        verify(stockfishService).evaluate(beforeFen, 10);
        verify(stockfishService).evaluate(afterFen, 10);
    }

    @Test
    void shouldHandleMateEvaluation() throws Exception {

        StockfishService stockfishService =
                mock(StockfishService.class);

        GameAnalysisService service =
                new GameAnalysisService(
                        stockfishService,
                        new MoveAnalysisService(),
                        new ExpectedPointsService()
                );

        when(stockfishService.evaluate("before", 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "e2e4", 50, null, 10
                ));

        when(stockfishService.evaluate("after", 10))
                .thenReturn(new StockfishEvaluationResponse(
                        "e7e5", null, 3, 10
                ));

        MoveAnalysisResponse result =
                service.analyzeMove("before", "after", 10);

        assertNull(result.centipawnLoss());

        assertEquals(3, result.afterMateIn());

        assertEquals(0.0,
                result.afterExpectedPoints(), 0.0001);

        assertEquals(
                MoveClassification.BLUNDER,
                result.classification()
        );
    }
}