package com.hermeschesscoach.dto;

/**
 * Aggregate totals for the selected day's trailing seven days, plus the same
 * totals for the seven days before that, so the coach can say whether the week
 * is improving. No games or usernames are exposed.
 */
public record CoachWeekComparison(
        String from,
        String to,
        int games,
        int mistakes,
        int blunders,
        int brilliantMoves,
        Double averageCentipawnLoss,
        int previousGames,
        int previousMistakes,
        int previousBlunders,
        Double previousAverageCentipawnLoss
) {
}
