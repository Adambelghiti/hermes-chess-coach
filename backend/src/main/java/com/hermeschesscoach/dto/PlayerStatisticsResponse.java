package com.hermeschesscoach.dto;

import com.hermeschesscoach.model.MoveClassification;

import java.util.Map;

public record PlayerStatisticsResponse(
        String color,
        String playerName,
        Integer playerRating,
        int moveCount,
        Map<MoveClassification, Integer> classificationCounts,
        int centipawnLossCount,
        Double averageCentipawnLoss,
        int expectedPointsLossCount,
        Double averageExpectedPointsLoss
) {
    public PlayerStatisticsResponse {
        classificationCounts = Map.copyOf(classificationCounts);
    }
}
