package com.hermeschesscoach.dto;

/**
 * One legal acceptance of a retained offer, plus the newly proved compensation.
 * {@code matingReply} is the verified mate-in-one reply, or {@code null} when the
 * compensation is a safe material regain worth {@code regainedMaterial} centipawns.
 */
public record RetainedOfferEvidence(String acceptanceMove, String matingReply, int regainedMaterial) {

    public RetainedOfferEvidence {
        if (regainedMaterial < 0) {
            throw new IllegalArgumentException("Regained material must not be negative");
        }
        if (matingReply != null && regainedMaterial != 0) {
            throw new IllegalArgumentException("Mate evidence must not also claim material regain");
        }
    }

    /** Mate-only evidence, kept for existing callers and tests. */
    public RetainedOfferEvidence(String acceptanceMove, String matingReply) {
        this(acceptanceMove, matingReply, 0);
    }

    public boolean mating() {
        return matingReply != null;
    }
}
