package com.hermeschesscoach.dto;

import java.util.List;

public record GameAnalysisResponse(
        int moveCount,
        List<String> positions,
        List<AnalyzedMoveResponse> moves,
        GameStatisticsResponse statistics
) {
    // Preserve the existing constructor for callers that do not supply statistics.
    public GameAnalysisResponse(
            int moveCount, List<String> positions, List<AnalyzedMoveResponse> moves) {
        this(moveCount, positions, moves, null);
    }
}
