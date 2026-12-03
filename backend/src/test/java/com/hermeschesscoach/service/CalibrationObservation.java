package com.hermeschesscoach.service;

import com.hermeschesscoach.model.MoveClassification;

import java.util.Objects;

/** The classifier's prediction for one labelled calibration position. */
record CalibrationObservation(
        CalibrationCase calibrationCase,
        String san,
        String uci,
        MoveClassification classification,
        double expectedPointsLoss,
        int centipawns,
        long elapsedMillis
) {
    CalibrationObservation {
        Objects.requireNonNull(calibrationCase, "calibrationCase");
        Objects.requireNonNull(classification, "classification");
    }

    boolean expectedBrilliant() {
        return calibrationCase.expectedBrilliant();
    }

    boolean predictedBrilliant() {
        return classification == MoveClassification.BRILLIANT;
    }

    String outcome() {
        if (expectedBrilliant() && predictedBrilliant()) {
            return "TP";
        }
        if (!expectedBrilliant() && predictedBrilliant()) {
            return "FP";
        }
        if (!expectedBrilliant()) {
            return "TN";
        }
        return "FN";
    }
}
