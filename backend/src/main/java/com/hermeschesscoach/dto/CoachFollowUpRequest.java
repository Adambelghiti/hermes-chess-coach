package com.hermeschesscoach.dto;

/**
 * A follow-up question about the aggregate report. The question is free text
 * but the answer is restricted to a small set of training topics.
 */
public record CoachFollowUpRequest(
        String question,
        String date,
        Integer minRating,
        Integer maxRating
) {
}
