package com.hermeschesscoach.dto;

public record ChessGamePlayer(
        String username,
        Integer rating,
        String result
) {
}
