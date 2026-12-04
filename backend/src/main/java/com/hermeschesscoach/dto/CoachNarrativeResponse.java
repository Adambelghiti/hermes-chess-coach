package com.hermeschesscoach.dto;

import java.util.List;

/** A short coaching note plus concrete drills for the selected day. */
public record CoachNarrativeResponse(
        String date,
        String source,
        String headline,
        String narrative,
        List<String> drills,
        String generatedAt
) {

    public CoachNarrativeResponse {
        drills = drills == null ? List.of() : List.copyOf(drills);
    }
}
