package com.hermeschesscoach.dto;

public record PracticePlayedMove(
        int ply,
        int moveNumber,
        String color,
        String uci,
        String classification,
        Integer centipawnLoss,
        String bestMove,
        String comment
) {}
