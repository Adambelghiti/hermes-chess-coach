package com.hermeschesscoach.dto;

import java.util.List;

/** The training plan for one day, with completion streaks. */
public record CoachTrainingPlan(
        String date,
        List<CoachTrainingDrill> drills,
        int completedToday,
        int streak,
        int longestStreak
) {

    public CoachTrainingPlan {
        drills = drills == null ? List.of() : List.copyOf(drills);
    }
}
