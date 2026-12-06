package com.hermeschesscoach.model;

import java.util.List;
import java.util.Map;

/** Persisted drill completions, keyed by training axis and stored as ISO dates. */
public record CoachTrainingFile(Map<String, List<String>> completions) {

    public CoachTrainingFile {
        completions = completions == null ? Map.of() : Map.copyOf(completions);
    }

    public static CoachTrainingFile empty() {
        return new CoachTrainingFile(Map.of());
    }
}
