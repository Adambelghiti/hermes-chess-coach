package com.hermeschesscoach.dto;

public record CoachStatusResponse(
        String application,
        String status,
        String engine,
        String version
) {
}
