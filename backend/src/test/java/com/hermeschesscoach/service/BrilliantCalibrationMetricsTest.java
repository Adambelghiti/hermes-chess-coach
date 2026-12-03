package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BrilliantCalibrationMetricsTest {
    @Test
    void calculatesTinySampleMetricsWithoutClaimingGeneralAccuracy() {
        var metrics = new BrilliantCalibrationMetrics(1, 0, 1, 1);
        assertEquals(3, metrics.total());
        assertEquals(1.0, metrics.precision());
        assertEquals(0.5, metrics.recall());
        assertEquals(0.0, metrics.falsePositiveRate());
        assertEquals(2.0 / 3.0, metrics.accuracy());
    }

    @Test
    void countsFalsePositivesAndFalseNegativesIndependently() {
        var metrics = new BrilliantCalibrationMetrics(3, 1, 2, 4);
        assertEquals(10, metrics.total());
        assertEquals(3.0 / 4.0, metrics.precision());
        assertEquals(3.0 / 7.0, metrics.recall());
        assertEquals(1.0 / 3.0, metrics.falsePositiveRate());
        assertEquals(0.5, metrics.accuracy());
    }

    @Test
    void precisionDoesNotRequireActualNegatives() {
        assertEquals(1.0, new BrilliantCalibrationMetrics(2, 0, 0, 1).precision());
    }

    @Test
    void computesF1FromPrecisionAndRecall() {
        assertEquals(2.0 / 3.0, new BrilliantCalibrationMetrics(1, 0, 1, 1).f1());
        // F1 = 2TP / (2TP + FP + FN) = 4 / (4 + 2 + 3) = 4/9.
        assertEquals(4.0 / 9.0, new BrilliantCalibrationMetrics(2, 2, 0, 3).f1());
    }

    @Test
    void f1IsUnavailableWhenPrecisionOrRecallIsUnavailable() {
        assertTrue(Double.isNaN(new BrilliantCalibrationMetrics(0, 0, 0, 0).f1()));
        assertTrue(Double.isNaN(new BrilliantCalibrationMetrics(0, 0, 2, 0).f1()));
        assertTrue(Double.isNaN(new BrilliantCalibrationMetrics(0, 1, 0, 0).f1()));
    }

    @Test
    void absentDenominatorsAreUnavailableRatherThanPerfectOrZeroAccuracy() {
        var empty = new BrilliantCalibrationMetrics(0, 0, 0, 0);
        assertTrue(Double.isNaN(empty.precision()));
        assertTrue(Double.isNaN(empty.recall()));
        assertTrue(Double.isNaN(empty.falsePositiveRate()));
        assertTrue(Double.isNaN(empty.accuracy()));
        assertEquals("N/A", BrilliantCalibrationMetrics.percentage(empty.precision()));
        assertEquals("50.00%", BrilliantCalibrationMetrics.percentage(0.5));
        assertTrue(Double.isNaN(new BrilliantCalibrationMetrics(0, 0, 2, 0).recall()));
        assertEquals(0.0, new BrilliantCalibrationMetrics(0, 1, 0, 0).precision());
    }
}
