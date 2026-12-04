package com.hermeschesscoach.dto;

/** The day's game with the highest average centipawn loss. */
public record CoachWorstGame(
        String url,
        String account,
        String color,
        String opponent,
        Integer opponentRating,
        String result,
        String playedAt,
        int moveCount,
        int blunders,
        double averageCentipawnLoss
) {}
