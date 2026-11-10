package com.hermeschesscoach.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ChessGameResponse(
        String url,
        String pgn,
        @JsonProperty("time_class") String timeClass,
        ChessGamePlayer white,
        ChessGamePlayer black
) {}