package com.hermeschesscoach.dto;

import java.util.List;

/** A short coaching note plus concrete drills for the selected day. */
public record CoachNarrativeResponse(
        String date,
        String source,
        String headline,
        String narrative,
        List<String> drills,
        String generatedAt,
        CoachWeekComparison week
) {

    public CoachNarrativeResponse {
        drills = drills == null ? List.of() : List.copyOf(drills);
    }

    /** Compatibility constructor for callers written before the weekly comparison. */
    public CoachNarrativeResponse(
            String date,
            String source,
            String headline,
            String narrative,
            List<String> drills,
            String generatedAt) {
        this(date, source, headline, narrative, drills, generatedAt, null);
    }
}
