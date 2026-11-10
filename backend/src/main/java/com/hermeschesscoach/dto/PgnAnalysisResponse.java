package com.hermeschesscoach.dto;

public record PgnAnalysisResponse(
        String whitePlayer,
        String blackPlayer,
        int moveCount,
        String finalFen
) {}
