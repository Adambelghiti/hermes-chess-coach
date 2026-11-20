package com.hermeschesscoach.dto;

import java.time.Instant;

public record ReviewJobResponse(
        String id, ReviewJobState state, Instant submittedAt, Instant startedAt,
        Instant finishedAt, Instant deadlineAt, ReviewErrorResponse error
) {}
