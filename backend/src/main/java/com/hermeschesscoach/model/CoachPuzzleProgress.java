package com.hermeschesscoach.model;

/**
 * Spaced-repetition state for one personal puzzle. {@code streak} counts
 * consecutive correct attempts; {@code intervalDays} is the delay that was
 * granted after the most recent correct attempt (0 after a miss).
 */
public record CoachPuzzleProgress(
        String id,
        int attempts,
        int successes,
        int streak,
        int intervalDays,
        String dueDate,
        String lastAttemptAt
) {}
