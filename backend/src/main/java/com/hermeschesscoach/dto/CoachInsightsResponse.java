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
        List<CoachCount> patterns,
        List<CoachTrendPoint> trend,
        List<CoachRadarMetric> baselineRadar,
        int trendDays,
        List<CoachOpeningReport> repertoire,
        CoachSessionReport sessions
) {

    /** Compatibility constructor for callers written before repertoire/sessions existed. */
    public CoachInsightsResponse(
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
            List<CoachCount> patterns,
            List<CoachTrendPoint> trend,
            List<CoachRadarMetric> baselineRadar,
            int trendDays) {
        this(accounts, generatedAt, date, games, flaggedMoves, minRating, maxRating, daily,
                radar, openings, moveNumbers, phases, pieces, squares, patterns,
                trend, baselineRadar, trendDays, List.of(), null);
    }

    /** Compatibility constructor for callers written before trends existed. */
    public CoachInsightsResponse(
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
            List<CoachCount> patterns) {
        this(accounts, generatedAt, date, games, flaggedMoves, minRating, maxRating, daily,
                radar, openings, moveNumbers, phases, pieces, squares, patterns,
                List.of(), List.of(), 30, List.of(), null);
    }

    public CoachInsightsResponse {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
        radar = radar == null ? List.of() : List.copyOf(radar);
        openings = openings == null ? List.of() : List.copyOf(openings);
        moveNumbers = moveNumbers == null ? List.of() : List.copyOf(moveNumbers);
        phases = phases == null ? List.of() : List.copyOf(phases);
        pieces = pieces == null ? List.of() : List.copyOf(pieces);
        squares = squares == null ? List.of() : List.copyOf(squares);
        patterns = patterns == null ? List.of() : List.copyOf(patterns);
        trend = trend == null ? List.of() : List.copyOf(trend);
        baselineRadar = baselineRadar == null ? List.of() : List.copyOf(baselineRadar);
        repertoire = repertoire == null ? List.of() : List.copyOf(repertoire);
    }
}
