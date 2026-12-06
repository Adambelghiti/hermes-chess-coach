package com.hermeschesscoach.dto;

/** Two daily reports side by side for the compare view. */
public record CoachCompareResponse(
        String from,
        String to,
        CoachInsightsResponse fromInsights,
        CoachInsightsResponse toInsights
) {
}
