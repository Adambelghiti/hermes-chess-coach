package com.hermeschesscoach.dto;

public record SacrificeCandidate(
        String square,
        String piece,
        int pieceValue,
        int beforeRisk,
        int afterRisk,
        int sacrificeValue,
        boolean movedPiece
) {}