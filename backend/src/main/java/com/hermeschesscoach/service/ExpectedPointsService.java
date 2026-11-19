package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.springframework.stereotype.Service;

@Service
public class ExpectedPointsService {

    private static final double SCALE = 400.0;

    public double calculateExpectedPoints(int centipawns) {

        // Convert the engine evaluation to expected points.
        return 1.0 / (1.0 + Math.exp(-centipawns / SCALE));
    }

    public double calculateExpectedPointsLoss(
            int beforeScore, int afterScore) {

        // Evaluate both positions from the player's perspective.
        double beforePoints =
                calculateExpectedPoints(beforeScore);

        double afterPoints =
                calculateExpectedPoints(-afterScore);

        // Prevent negative expected points loss.
        return Math.max(0.0, beforePoints - afterPoints);
    }

    public double calculateExpectedPoints(
            StockfishEvaluationResponse evaluation) {

        // Handle forced mate evaluations.
        if (evaluation.mateIn() != null) {

            if (evaluation.mateIn() > 0) {
                return 1.0;
            }

            return 0.0;
        }

        // Handle regular centipawn evaluations.
        if (evaluation.centipawns() != null) {
            return calculateExpectedPoints(evaluation.centipawns());
        }

        throw new IllegalArgumentException(
                "Missing engine evaluation"
        );
    }
}