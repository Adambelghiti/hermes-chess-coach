package com.hermeschesscoach.dto;

import com.hermeschesscoach.model.MoveClassification;

public record MoveAnalysisResponse(
        String bestMove,
        Integer beforeEvaluation,
        Integer afterEvaluation,
        Integer centipawnLoss,
        MoveClassification classification
) {}