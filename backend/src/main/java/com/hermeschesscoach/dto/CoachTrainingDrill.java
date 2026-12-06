package com.hermeschesscoach.dto;

/** One training drill, its completion streak, and the next-day radar result. */
public record CoachTrainingDrill(
        String id,
        String axis,
        String label,
        String description,
        boolean completedToday,
        int completions,
        int streak,
        Double currentShare,
        Double nextDayShare
) {
}
