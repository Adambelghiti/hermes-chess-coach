package com.hermeschesscoach.dto;

import java.util.List;

/** A constrained answer plus the topics the coach is allowed to discuss. */
public record CoachFollowUpResponse(
        String question,
        String answer,
        String source,
        List<String> topics
) {

    public CoachFollowUpResponse {
        topics = topics == null ? List.of() : List.copyOf(topics);
    }
}
