package com.hermeschesscoach.service;

import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CalibrationReportTest {

    @TempDir
    Path tempDir;

    private static CalibrationCase testCase(
            String id, Integer rating, String engine, boolean expectedBrilliant) {
        return new CalibrationCase(
                id,
                id + ".pgn",
                10,
                expectedBrilliant,
                rating,
                engine,
                "rapid",
                null
        );
    }

    private static CalibrationObservation observation(
            CalibrationCase testCase,
            MoveClassification classification,
            double expectedPointsLoss) {
        return new CalibrationObservation(
                testCase,
                "Nf3",
                "g1f3",
                classification,
                expectedPointsLoss,
                200,
                12L
        );
    }

    @Test
    void computesConfusionCountsAndOverallMetrics() {
        var observations = List.of(
                observation(testCase("tp", 1500, "Torch Human / Standard", true),
                        MoveClassification.BRILLIANT, 0.0),
                observation(testCase("fp", 1500, "Torch Human / Standard", false),
                        MoveClassification.BRILLIANT, 0.0),
                observation(testCase("tn", 1500, "Torch Human / Standard", false),
                        MoveClassification.GOOD, 0.03),
                observation(testCase("fn", 1500, "Torch Human / Standard", true),
                        MoveClassification.GOOD, 0.03)
        );

        String report = CalibrationReport.markdown(Path.of("cases.csv"), 15, observations);

        assertTrue(report.contains("Depth: 15"), report);
        assertTrue(report.contains("| 4 | 1 | 1 | 1 | 1 |"), report);
        assertTrue(report.contains("50.00%"), report);
        assertTrue(report.contains("TP"), report);
        assertTrue(report.contains("FP"), report);
        assertTrue(report.contains("TN"), report);
        assertTrue(report.contains("FN"), report);
    }

    @Test
    void groupsByRatingBandAndEngineProfile() {
        var observations = List.of(
                observation(testCase("a", 800, "Torch Human / Standard", true),
                        MoveClassification.BRILLIANT, 0.0),
                observation(testCase("b", 1500, "Torch Human / Standard", false),
                        MoveClassification.GOOD, 0.03),
                observation(testCase("c", 2100, "Stockfish 16.1 NNUE", false),
                        MoveClassification.GOOD, 0.03),
                observation(testCase("d", null, null, true),
                        MoveClassification.GOOD, 0.03)
        );

        String report = CalibrationReport.markdown(Path.of("cases.csv"), 20, observations);

        assertTrue(report.contains("## By rating band"), report);
        assertTrue(report.contains("<1000"), report);
        assertTrue(report.contains("1000-1599"), report);
        assertTrue(report.contains("1600+"), report);
        assertTrue(report.contains("unknown"), report);

        assertTrue(report.contains("## By engine profile"), report);
        assertTrue(report.contains("Torch Human / Standard"), report);
        assertTrue(report.contains("Stockfish 16.1 NNUE"), report);
        assertTrue(report.contains("unspecified"), report);
    }

    @Test
    void reportsUnavailableMetricsForSingleClassSamples() {
        var observations = List.of(
                observation(testCase("tp", 1500, "Torch Human / Standard", true),
                        MoveClassification.BRILLIANT, 0.0),
                observation(testCase("fn", 1500, "Torch Human / Standard", true),
                        MoveClassification.GOOD, 0.03)
        );

        String report = CalibrationReport.markdown(Path.of("cases.csv"), 15, observations);

        // No predicted positives means precision and F1 are unavailable, not 100%.
        assertTrue(report.contains("N/A"), report);
    }

    @Test
    void includesTheProvenanceCaveatAndDoesNotClaimGeneralAccuracy() {
        var report = CalibrationReport.markdown(
                Path.of("cases.csv"),
                15,
                List.of(observation(testCase("tp", 1500, null, true),
                        MoveClassification.BRILLIANT, 0.0))
        );

        assertTrue(report.contains("user-supplied"), report);
        assertTrue(report.contains("not revalidated"), report);
        assertTrue(report.contains("not held-out"), report);
    }

    @Test
    void writesCsvWithQuotedFieldsAndOutcomeLabels() {
        CalibrationCase withQuotes = new CalibrationCase(
                "g1",
                "game01.pgn",
                25,
                true,
                1721,
                "Torch, Human",
                "rapid",
                "reviewed, \"manually\""
        );

        String csv = CalibrationReport.csv(List.of(
                observation(withQuotes, MoveClassification.BRILLIANT, 0.0)
        ));

        assertTrue(csv.startsWith("case_id,file,ply,expected,predicted,outcome"), csv);
        assertTrue(csv.contains("\"Torch, Human\""), csv);
        assertTrue(csv.contains("\"reviewed, \"\"manually\"\"\""), csv);
        assertTrue(csv.contains("TP"), csv);
    }

    @Test
    void writesUtf8ReportAndCreatesParentDirectories() throws IOException {
        Path target = tempDir.resolve("nested/report.md");

        CalibrationReport.write(target, "# Report\n");

        assertEquals("# Report\n", Files.readString(target));
    }
}
