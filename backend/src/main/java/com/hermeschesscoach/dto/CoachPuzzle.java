package com.hermeschesscoach.dto;

import java.util.List;

/**
 * A personal puzzle built from one of the player's own flagged moves. The FEN
 * is the position *before* the mistake, so the player is asked to find the move
 * they should have played.
 */
public record CoachPuzzle(
        String id,
        String gameUrl,
        String account,
        String color,
        String opponent,
        Integer opponentRating,
        String playedAt,
        int moveNumber,
        int ply,
        String fen,
        String playedSan,
        String playedUci,
        String classification,
        Integer centipawnLoss,
        String phase,
        List<String> patterns,
        String dueDate,
        int attempts,
        int successes,
        int intervalDays,
        boolean due
) {

    public CoachPuzzle {
        patterns = patterns == null ? List.of() : List.copyOf(patterns);
    }
}
