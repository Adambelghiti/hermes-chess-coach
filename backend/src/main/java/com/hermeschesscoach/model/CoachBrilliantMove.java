package com.hermeschesscoach.model;

/**
 * A brilliant move kept with enough context to replay it and show the evidence
 * that triggered the classification. Stored only for the coached account.
 */
public record CoachBrilliantMove(
        int ply,
        int moveNumber,
        String color,
        String san,
        String uci,
        String beforeFen,
        String afterFen,
        String bestMove,
        Integer centipawns,
        Integer mateIn,
        Integer sacrificeValue,
        String reason
) {
}
