package com.hermeschesscoach.dto;

import java.util.List;

public record GameAnalysisResponse(
        int moveCount,
        List<String> positions,
        List<MoveAnalysisResponse> moves
) {}