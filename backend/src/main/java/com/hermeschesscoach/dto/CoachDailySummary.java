package com.hermeschesscoach.dto;

/** A single day's report across every coached account. */
public record CoachDailySummary(
        String date,
        int games,
        int mistakes,
        int blunders,
        int brilliantMoves,
        Double averageCentipawnLoss,
        CoachWorstGame worstGame
) {}
