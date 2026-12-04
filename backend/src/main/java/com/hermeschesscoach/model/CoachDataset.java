package com.hermeschesscoach.model;

import java.util.List;

/** Persisted coach history: the games and flagged moves used for insights. */
public record CoachDataset(
        String generatedAt,
        List<CoachGameRecord> games
) {

    public CoachDataset {
        games = games == null ? List.of() : List.copyOf(games);
    }

    public static CoachDataset empty() {
        return new CoachDataset(null, List.of());
    }
}
