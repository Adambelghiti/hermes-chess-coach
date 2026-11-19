package com.hermeschesscoach.dto;

import java.util.List;

public record MultiPvResponse(
        String bestMove,
        List<EngineLine> lines
) {}