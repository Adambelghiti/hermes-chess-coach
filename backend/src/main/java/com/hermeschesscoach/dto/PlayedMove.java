package com.hermeschesscoach.dto;

public record PlayedMove(
        int ply,
        int moveNumber,
        String color,
        String playerName,
        Integer playerRating,
        String uci,
        String san,
        String beforeFen,
        String afterFen
) {}