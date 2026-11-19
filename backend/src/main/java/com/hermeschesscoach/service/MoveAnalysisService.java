package com.hermeschesscoach.service;

import com.hermeschesscoach.model.MoveClassification;
import org.springframework.stereotype.Service;

@Service
public class MoveAnalysisService {

    public int calculateCentipawnLoss(
            int beforeScore, int afterScore) {

        // Convert the opponent's score to the player's perspective.
        int afterFromPlayerPerspective = -afterScore;

        // Prevent negative centipawn loss.
        return Math.max(0, beforeScore - afterFromPlayerPerspective);
    }

    public MoveClassification classifyMove(int loss) {

        // Classify moves according to centipawn loss.
        if (loss < 20) {
            return MoveClassification.EXCELLENT;
        }

        if (loss < 50) {
            return MoveClassification.GOOD;
        }

        if (loss < 100) {
            return MoveClassification.INACCURACY;
        }

        if (loss < 200) {
            return MoveClassification.MISTAKE;
        }

        return MoveClassification.BLUNDER;
    }

    public MoveClassification classifyExpectedPointsLoss(
            double loss) {

        if (!Double.isFinite(loss)
                || loss < 0.0 || loss > 1.0) {
            throw new IllegalArgumentException(
                    "Invalid expected points loss"
            );
        }

        // Classify the move using expected points thresholds.
        if (loss == 0.0) {
            return MoveClassification.BEST;
        }

        if (loss < 0.02) {
            return MoveClassification.EXCELLENT;
        }

        if (loss < 0.05) {
            return MoveClassification.GOOD;
        }

        if (loss < 0.10) {
            return MoveClassification.INACCURACY;
        }

        if (loss < 0.20) {
            return MoveClassification.MISTAKE;
        }

        return MoveClassification.BLUNDER;
    }
}