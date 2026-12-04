package com.hermeschesscoach.model;

import java.util.List;

/**
 * A mistake or blunder played by a coached account, kept compact so the
 * persisted coach dataset stays small. The FENs are needed to re-derive
 * tactical patterns when insights are filtered by opponent rating.
 */
public record CoachFlaggedMove(
        int ply,
        int moveNumber,
        String color,
        String san,
        String uci,
        String beforeFen,
        String afterFen,
        String classification,
        Integer centipawnLoss,
        String phase,
        String piece,
        String square,
        List<String> patterns
) {

    public CoachFlaggedMove {
        patterns = patterns == null ? List.of() : List.copyOf(patterns);
    }
}
