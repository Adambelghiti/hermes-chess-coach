package com.hermeschesscoach.dto;

public record GameReviewRequest(
        String pgn,
        Integer depth
) {}