package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.AnalyzedMoveResponse;
import com.hermeschesscoach.dto.GameStatisticsResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.PlayerStatisticsResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class GameStatisticsService {

    public GameStatisticsResponse summarize(List<AnalyzedMoveResponse> moves) {
        return new GameStatisticsResponse(
                summarizeSide(moves, "WHITE"),
                summarizeSide(moves, "BLACK")
        );
    }

    private PlayerStatisticsResponse summarizeSide(
            List<AnalyzedMoveResponse> moves, String color) {

        Map<MoveClassification, Integer> classifications =
                new EnumMap<>(MoveClassification.class);
        for (MoveClassification classification : MoveClassification.values()) {
            classifications.put(classification, 0);
        }

        String playerName = null;
        Integer playerRating = null;
        int moveCount = 0;
        int centipawnLossCount = 0;
        int expectedPointsLossCount = 0;
        double centipawnLossSum = 0.0;
        double expectedPointsLossSum = 0.0;

        for (AnalyzedMoveResponse analyzedMove : moves) {
            PlayedMove move = analyzedMove.move();
            if (!color.equals(move.color())) {
                continue;
            }
            if (moveCount == 0) {
                playerName = move.playerName();
                playerRating = move.playerRating();
            }
            moveCount++;

            // Use the final classification, including brilliant/best normalization.
            MoveAnalysisResponse analysis = analyzedMove.analysis();
            if (analysis == null) {
                continue;
            }
            if (analysis.classification() != null) {
                classifications.merge(analysis.classification(), 1, Integer::sum);
            }
            // Mate scores have no meaningful centipawn equivalent.
            if (analysis.centipawnLoss() != null
                    && analysis.beforeMateIn() == null
                    && analysis.afterMateIn() == null) {
                centipawnLossSum += analysis.centipawnLoss();
                centipawnLossCount++;
            }
            expectedPointsLossSum += analysis.expectedPointsLoss();
            expectedPointsLossCount++;
        }

        return new PlayerStatisticsResponse(
                color, playerName, playerRating, moveCount, classifications,
                centipawnLossCount,
                centipawnLossCount == 0 ? null : centipawnLossSum / centipawnLossCount,
                expectedPointsLossCount,
                expectedPointsLossCount == 0 ? null : expectedPointsLossSum / expectedPointsLossCount
        );
    }
}
