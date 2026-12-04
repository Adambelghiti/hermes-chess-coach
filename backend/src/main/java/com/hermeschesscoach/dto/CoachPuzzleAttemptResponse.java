package com.hermeschesscoach.dto;

import java.util.List;

/**
 * Result of one puzzle attempt. The engine line is revealed only after the
 * player commits a move, so the list endpoint never leaks the answer.
 */
public record CoachPuzzleAttemptResponse(
        String id,
        boolean correct,
        String playedUci,
        String bestMove,
        List<String> line,
        List<String> lineSan,
        Integer centipawns,
        Integer mateIn,
        String message,
        CoachPuzzle puzzle
) {

    public CoachPuzzleAttemptResponse {
        line = line == null ? List.of() : List.copyOf(line);
        lineSan = lineSan == null ? List.of() : List.copyOf(lineSan);
    }
}
