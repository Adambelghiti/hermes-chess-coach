package com.hermeschesscoach.dto;

/** Win rate and mistake cost for one ECO/opening and colour over a window. */
public record CoachOpeningReport(
        String eco,
        String name,
        String color,
        int games,
        int wins,
        int losses,
        int draws,
        double winRate,
        Double averageCpl,
        int mistakes,
        int blunders,
        Double mistakesPer100Moves
) {
}
