package com.hermeschesscoach.service;

import java.util.Locale;

/** Confusion counts for ONE named labeled sample. Never merge constructed policy controls with real labels. */
record BrilliantCalibrationMetrics(int truePositives, int falsePositives, int trueNegatives, int falseNegatives) {
    BrilliantCalibrationMetrics {
        if (truePositives < 0 || falsePositives < 0 || trueNegatives < 0 || falseNegatives < 0) {
            throw new IllegalArgumentException("Confusion counts must be non-negative");
        }
    }

    long total() { return (long) truePositives + falsePositives + trueNegatives + falseNegatives; }
    double precision() { return ratio(truePositives, (long) truePositives + falsePositives); }
    double recall() { return ratio(truePositives, (long) truePositives + falseNegatives); }
    double falsePositiveRate() { return ratio(falsePositives, (long) falsePositives + trueNegatives); }
    double accuracy() { return ratio((long) truePositives + trueNegatives, total()); }

    double f1() {
        double precision = precision();
        double recall = recall();
        if (Double.isNaN(precision) || Double.isNaN(recall)) {
            return Double.NaN;
        }
        long denominator = 2L * truePositives + falsePositives + falseNegatives;
        return denominator == 0 ? Double.NaN : (2.0 * truePositives) / denominator;
    }

    private double ratio(long numerator, long denominator) {
        return denominator == 0 ? Double.NaN : (double) numerator / denominator;
    }

    static String percentage(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.2f%%", 100.0 * value) : "N/A";
    }
}
