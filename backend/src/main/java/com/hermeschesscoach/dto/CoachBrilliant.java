package com.hermeschesscoach.dto;

/** One brilliant move with the game context needed to replay it. */
public record CoachBrilliant(
        String gameUrl,
        String account,
        String color,
        String opponent,
        Integer opponentRating,
        String result,
        String playedAt,
        String timeClass,
        int moveNumber,
        int ply,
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
