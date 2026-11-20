package com.hermeschesscoach.dto;

import java.util.List;

public record SacrificeCandidate(
        String square,
        String piece,
        int pieceValue,
        int beforeRisk,
        int afterRisk,
        int sacrificeValue,
        boolean movedPiece,
        List<RetainedOfferEvidence> retainedOfferEvidence
) {
    public SacrificeCandidate {
        retainedOfferEvidence = List.copyOf(retainedOfferEvidence);
    }

    public SacrificeCandidate(String square, String piece, int pieceValue,
            int beforeRisk, int afterRisk, int sacrificeValue, boolean movedPiece) {
        this(square, piece, pieceValue, beforeRisk, afterRisk, sacrificeValue, movedPiece, List.of());
    }
}
