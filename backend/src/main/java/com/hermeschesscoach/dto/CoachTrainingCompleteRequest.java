package com.hermeschesscoach.dto;

/** Request to mark one drill complete. The date defaults to the coach time zone. */
public record CoachTrainingCompleteRequest(
        String drillId,
        String date,
        Integer minRating,
        Integer maxRating
) {
}
