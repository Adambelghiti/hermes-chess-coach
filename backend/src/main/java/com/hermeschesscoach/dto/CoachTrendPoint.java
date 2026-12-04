package com.hermeschesscoach.dto;

/**
 * One calendar day in the multi-day trend. Days without games are kept so the
 * chart can show gaps instead of silently compressing the timeline.
 *
 * {@code mistakesPer100Moves} counts both mistakes and blunders, which keeps it
 * comparable with the daily "mistakes + blunders" headline.
 */
public record CoachTrendPoint(
        String date,
        int games,
        int moves,
        int mistakes,
        int blunders,
        int brilliantMoves,
        Double averageCentipawnLoss,
        Double mistakesPer100Moves
) {}
