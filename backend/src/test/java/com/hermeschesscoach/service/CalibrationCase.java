package com.hermeschesscoach.service;

import java.util.Objects;

/**
 * One labelled calibration position. Labels are supplied by a human reviewer;
 * they are never inferred or scraped from Chess.com.
 */
record CalibrationCase(
        String caseId,
        String fileName,
        int ply,
        boolean expectedBrilliant,
        Integer rating,
        String engine,
        String timeClass,
        String note
) {
    CalibrationCase {
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(fileName, "fileName");
    }

    String label() {
        return expectedBrilliant ? "BRILLIANT" : "NOT_BRILLIANT";
    }
}
