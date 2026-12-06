package com.hermeschesscoach.dto;

import java.util.List;

/**
 * Session and tilt signals: time-class split, time of day, session length and
 * whether blunder rate rises after a run of losses.
 */
public record CoachSessionReport(
        List<CoachTimeClassSplit> timeClasses,
        List<CoachCount> timeOfDay,
        int sessions,
        double averageSessionMinutes,
        int longestLossStreak,
        Double blunderRateAfterThreeLosses,
        Double overallBlunderRate,
        String insight
) {

    public CoachSessionReport {
        timeClasses = timeClasses == null ? List.of() : List.copyOf(timeClasses);
        timeOfDay = timeOfDay == null ? List.of() : List.copyOf(timeOfDay);
    }
}
