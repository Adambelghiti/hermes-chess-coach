package com.hermeschesscoach.dto;

/** Performance split for one Chess.com time class (bullet, blitz, rapid...). */
public record CoachTimeClassSplit(
        String timeClass,
        int games,
        int wins,
        int losses,
        int draws,
        double winRate,
        Double averageCpl,
        Double mistakesPer100Moves
) {
}
