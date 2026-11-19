package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import static org.junit.jupiter.api.Assertions.*;

class ExpectedPointsServiceTest {

    private final ExpectedPointsService service =
            new ExpectedPointsService();

    @Test
    void shouldReturnEqualExpectedPoints() {

        double result =
                service.calculateExpectedPoints(0);

        assertEquals(0.5, result, 0.0001);
    }

    @Test
    void shouldReturnHigherPointsForWinningPosition() {

        double result =
                service.calculateExpectedPoints(300);

        assertTrue(result > 0.5);
    }

    @Test
    void shouldReturnLowerPointsForLosingPosition() {

        double result =
                service.calculateExpectedPoints(-300);

        assertTrue(result < 0.5);
    }

    @Test
    void shouldPreventNegativeLoss() {

        double loss =
                service.calculateExpectedPointsLoss(50, -80);

        assertEquals(0.0, loss, 0.0001);
    }

    @Test
    void shouldPenalizeLossInEqualPositionMore() {

        double balancedPositionLoss =
                service.calculateExpectedPointsLoss(50, 150);

        double winningPositionLoss =
                service.calculateExpectedPointsLoss(1200, -1000);

        assertTrue(balancedPositionLoss > winningPositionLoss);
    }

    @Test
    void shouldReturnMaximumPointsForWinningMate() {

        StockfishEvaluationResponse evaluation =
                new StockfishEvaluationResponse(
                        "e2e4", null, 3, 10
                );

        assertEquals(
            1.0,
        service.calculateExpectedPoints(evaluation),
                0.0001
    );
    }

    @Test
    void shouldReturnZeroPointsForLosingMate() {

        StockfishEvaluationResponse evaluation =
                new StockfishEvaluationResponse(
                        "e2e4", null, -3, 10
                );

        assertEquals(
            0.0,
        service.calculateExpectedPoints(evaluation),
                0.0001
    );
    }

    @Test
    void shouldHandleRegularEngineEvaluation() {

        StockfishEvaluationResponse evaluation =
                new StockfishEvaluationResponse(
                        "e2e4", 0, null, 10
                );

        assertEquals(
            0.5,
        service.calculateExpectedPoints(evaluation),
                0.0001
    );
    }
}