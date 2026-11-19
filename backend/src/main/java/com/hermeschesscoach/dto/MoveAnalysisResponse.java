package com.hermeschesscoach.dto;

import com.hermeschesscoach.model.MoveClassification;

public record MoveAnalysisResponse(
        String bestMove,
        Integer beforeEvaluation,
        Integer afterEvaluation,
        Integer beforeMateIn,
        Integer afterMateIn,
        Integer centipawnLoss,
        double beforeExpectedPoints,
        double afterExpectedPoints,
        double expectedPointsLoss,
        MoveClassification classification
) {

    public MoveAnalysisResponse withClassification(
            MoveClassification newClassification) {

        return new MoveAnalysisResponse(
                bestMove,
                beforeEvaluation,
                afterEvaluation,
                beforeMateIn,
                afterMateIn,
                centipawnLoss,
                beforeExpectedPoints,
                afterExpectedPoints,
                expectedPointsLoss,
                newClassification
        );
    }
}