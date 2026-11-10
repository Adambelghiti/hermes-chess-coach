package com.hermeschesscoach.dto;

import java.util.List;

public record ChessMonthlyGamesResponse(
        List<ChessGameResponse> games
) {}