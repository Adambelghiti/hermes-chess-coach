package com.hermeschesscoach.dto;

import java.util.List;

public record CoachInsightsResponse(
        List<String> accounts,
        String generatedAt,
        String date,
        int games,
        int flaggedMoves,
        Integer minRating,
        Integer maxRating,
        CoachDailySummary daily,
        List<CoachRadarMetric> radar,
        List<CoachOpeningInsight> openings,
        List<CoachCount> moveNumbers,
        List<CoachPhaseInsight> phases,
        List<CoachCount> pieces,
        List<CoachCount> squares,
        List<CoachCount> patterns
) {

    public CoachInsightsResponse {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
        radar = radar == null ? List.of() : List.copyOf(radar);
        openings = openings == null ? List.of() : List.copyOf(openings);
        moveNumbers = moveNumbers == null ? List.of() : List.copyOf(moveNumbers);
        phases = phases == null ? List.of() : List.copyOf(phases);
        pieces = pieces == null ? List.of() : List.copyOf(pieces);
        squares = squares == null ? List.of() : List.copyOf(squares);
        patterns = patterns == null ? List.of() : List.copyOf(patterns);
    }
}
