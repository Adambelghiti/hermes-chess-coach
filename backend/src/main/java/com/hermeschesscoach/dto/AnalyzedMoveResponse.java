package com.hermeschesscoach.dto;

public record AnalyzedMoveResponse(
        PlayedMove move,
        MoveAnalysisResponse analysis,
        BrilliantMoveResponse brilliantDetails
) {

    public AnalyzedMoveResponse(
            PlayedMove move,
            MoveAnalysisResponse analysis) {

        this(move, analysis, null);
    }
}