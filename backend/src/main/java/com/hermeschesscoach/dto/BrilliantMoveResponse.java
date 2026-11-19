package com.hermeschesscoach.dto;

public record BrilliantMoveResponse(
        boolean brilliant,
        String reason,
        Integer sacrificeValue
) {}