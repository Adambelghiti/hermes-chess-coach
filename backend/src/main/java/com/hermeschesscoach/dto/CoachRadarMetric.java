package com.hermeschesscoach.dto;

/**
 * One weakness-radar axis. {@code count} is the number of flagged moves on
 * that axis and {@code value} is its share of all flagged moves (0–100).
 */
public record CoachRadarMetric(
        String key,
        String label,
        int count,
        int value
) {}
