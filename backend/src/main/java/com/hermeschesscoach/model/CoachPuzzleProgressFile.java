package com.hermeschesscoach.model;

import java.util.List;

/** Persisted puzzle-progress envelope, kept separate from the game dataset. */
public record CoachPuzzleProgressFile(List<CoachPuzzleProgress> puzzles) {

    public CoachPuzzleProgressFile {
        puzzles = puzzles == null ? List.of() : List.copyOf(puzzles);
    }

    public static CoachPuzzleProgressFile empty() {
        return new CoachPuzzleProgressFile(List.of());
    }
}
