package com.hermeschesscoach.dto;

import java.util.List;

public record PracticeGameResponse(
        String id,
        String fen,
        String playerColor,
        String turn,
        int rating,
        String status,
        String result,
        String message,
        List<PracticePlayedMove> moves
) {

    public PracticeGameResponse {
        moves = moves == null ? List.of() : List.copyOf(moves);
    }
}
