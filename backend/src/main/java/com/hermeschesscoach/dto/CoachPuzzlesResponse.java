package com.hermeschesscoach.dto;

import java.util.List;

/** The due puzzles for the trainer, plus counters for the tab badge. */
public record CoachPuzzlesResponse(
        List<CoachPuzzle> puzzles,
        int due,
        int total
) {

    public CoachPuzzlesResponse {
        puzzles = puzzles == null ? List.of() : List.copyOf(puzzles);
    }
}
