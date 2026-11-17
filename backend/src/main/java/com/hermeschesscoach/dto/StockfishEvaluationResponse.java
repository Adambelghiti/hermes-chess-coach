package com.hermeschesscoach.dto;

public record StockfishEvaluationResponse(
        String bestMove,
        Integer centipawns,
        Integer mateIn,
        int depth
) {}