package com.hermeschesscoach.dto;

import java.util.List;

public record EngineLine(
        int rank,
        int depth,
        Integer centipawns,
        Integer mateIn,
        List<String> moves
) {}