package com.hermeschesscoach.dto;

import java.util.List;

public record CoachOpeningInsight(
        String eco,
        String name,
        int count,
        int games,
        List<String> examples
) {

    public CoachOpeningInsight {
        examples = examples == null ? List.of() : List.copyOf(examples);
    }
}
