package com.hermeschesscoach.model;

import java.util.List;

/** One analysed Chess.com game belonging to a coached account. */
public record CoachGameRecord(
        String url,
        String account,
        String color,
        Integer opponentRating,
        String opponent,
        String result,
        String playedAt,
        String eco,
        String opening,
        int moveCount,
        List<CoachFlaggedMove> flaggedMoves,
        int brilliantMoves,
        Double averageCentipawnLoss,
        int metricsVersion,
        String timeClass,
        List<CoachBrilliantMove> brilliantGallery
) {

    /**
     * Bumped whenever a stored metric changes meaning. Cached games written by
     * an older build are re-analysed when they fall inside a refresh window.
     */
    public static final int CURRENT_METRICS_VERSION = 3;

    public CoachGameRecord {
        flaggedMoves = flaggedMoves == null ? List.of() : List.copyOf(flaggedMoves);
        brilliantGallery = brilliantGallery == null ? List.of() : List.copyOf(brilliantGallery);
    }

    /** Compatibility constructor for datasets written before the brilliant gallery existed. */
    public CoachGameRecord(
            String url,
            String account,
            String color,
            Integer opponentRating,
            String opponent,
            String result,
            String playedAt,
            String eco,
            String opening,
            int moveCount,
            List<CoachFlaggedMove> flaggedMoves,
            int brilliantMoves,
            Double averageCentipawnLoss,
            int metricsVersion) {
        this(url, account, color, opponentRating, opponent, result, playedAt, eco, opening,
                moveCount, flaggedMoves, brilliantMoves, averageCentipawnLoss, metricsVersion,
                null, List.of());
    }

    /** Compatibility constructor for datasets written before daily metrics existed. */
    public CoachGameRecord(
            String url,
            String account,
            String color,
            Integer opponentRating,
            String opponent,
            String result,
            String playedAt,
            String eco,
            String opening,
            int moveCount,
            List<CoachFlaggedMove> flaggedMoves) {
        this(url, account, color, opponentRating, opponent, result, playedAt, eco, opening,
                moveCount, flaggedMoves, 0, null, 0, null, List.of());
    }

    public boolean hasCurrentMetrics() {
        return metricsVersion >= CURRENT_METRICS_VERSION;
    }
}
