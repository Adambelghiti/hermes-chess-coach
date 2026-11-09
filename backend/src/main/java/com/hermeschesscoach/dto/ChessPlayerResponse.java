package com.hermeschesscoach.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ChessPlayerResponse(
        String username,
        String title,
        String url
) {
}
