package com.hermeschesscoach.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Renders calibration observations as Markdown and CSV, without claiming general accuracy. */
final class CalibrationReport {

    private static final List<String> RATING_BANDS =
            List.of("<1000", "1000-1599", "1600+", "unknown");

    private CalibrationReport() {
    }

    static String markdown(
            Path manifest,
            int depth,
            List<CalibrationObservation> observations) {

        BrilliantCalibrationMetrics overall = metrics(observations);

        StringBuilder report = new StringBuilder();
        report.append("# Brilliant calibration report\n\n");
        report.append("Manifest: `")
                .append(manifest.toString().replace('\\', '/'))
                .append("`\n\n");
        report.append("Depth: ").append(depth).append("\n\n");
        report.append("Samples: ").append(overall.total())
                .append(" (")
                .append(overall.truePositives() + overall.falseNegatives())
                .append(" positive, ")
                .append(overall.trueNegatives() + overall.falsePositives())
                .append(" negative)\n\n");

        report.append("| Total | TP | FP | TN | FN |\n");
        report.append("| --- | --- | --- | --- | --- |\n");
        report.append("| ").append(overall.total())
                .append(" | ").append(overall.truePositives())
                .append(" | ").append(overall.falsePositives())
                .append(" | ").append(overall.trueNegatives())
                .append(" | ").append(overall.falseNegatives())
                .append(" |\n\n");

        report.append("| Metric | Value |\n");
        report.append("| --- | --- |\n");
        appendMetric(report, "Precision", overall.precision());
        appendMetric(report, "Recall", overall.recall());
        appendMetric(report, "F1", overall.f1());
        appendMetric(report, "False-positive rate", overall.falsePositiveRate());
        appendMetric(report, "Accuracy", overall.accuracy());
        report.append('\n');

        appendRatingBandSection(report, observations);
        appendEngineSection(report, observations);

        report.append("## Provenance caveats\n\n");
        report.append("- Labels are **user-supplied** and **not revalidated** through ")
                .append("Chess.com's private classifier.\n");
        report.append("- This is a small development sample; results are **not held-out** ")
                .append("and do not claim general accuracy.\n");

        return report.toString();
    }

    static String csv(List<CalibrationObservation> observations) {
        StringBuilder csv = new StringBuilder();
        csv.append("case_id,file,ply,expected,predicted,outcome,rating,engine,")
                .append("time_class,note,san,uci,expected_points_loss,centipawns,elapsed_ms\n");

        for (CalibrationObservation observation : observations) {
            CalibrationCase calibrationCase = observation.calibrationCase();

            csv.append(csvField(calibrationCase.caseId())).append(',')
                    .append(csvField(calibrationCase.fileName())).append(',')
                    .append(calibrationCase.ply()).append(',')
                    .append(csvField(calibrationCase.label())).append(',')
                    .append(csvField(observation.classification().name())).append(',')
                    .append(csvField(observation.outcome())).append(',')
                    .append(calibrationCase.rating() == null ? "" : calibrationCase.rating()).append(',')
                    .append(csvField(calibrationCase.engine())).append(',')
                    .append(csvField(calibrationCase.timeClass())).append(',')
                    .append(csvField(calibrationCase.note())).append(',')
                    .append(csvField(observation.san())).append(',')
                    .append(csvField(observation.uci())).append(',')
                    .append(String.format(Locale.ROOT, "%.4f", observation.expectedPointsLoss())).append(',')
                    .append(observation.centipawns()).append(',')
                    .append(observation.elapsedMillis()).append('\n');
        }

        return csv.toString();
    }

    static void write(Path target, String content) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(target, content, StandardCharsets.UTF_8);
    }

    private static void appendMetric(
            StringBuilder report, String name, double value) {
        report.append("| ").append(name).append(" | ")
                .append(BrilliantCalibrationMetrics.percentage(value))
                .append(" |\n");
    }

    private static void appendRatingBandSection(
            StringBuilder report, List<CalibrationObservation> observations) {

        report.append("## By rating band\n\n");
        appendGroupHeader(report);

        for (String band : RATING_BANDS) {
            List<CalibrationObservation> group = observations.stream()
                    .filter(observation -> band.equals(ratingBand(observation)))
                    .toList();
            appendGroupRow(report, band, group);
        }

        report.append('\n');
    }

    private static void appendEngineSection(
            StringBuilder report, List<CalibrationObservation> observations) {

        report.append("## By engine profile\n\n");
        appendGroupHeader(report);

        Set<String> engines = new LinkedHashSet<>();
        for (CalibrationObservation observation : observations) {
            String engine = observation.calibrationCase().engine();
            if (engine != null) {
                engines.add(engine);
            }
        }

        for (String engine : engines) {
            List<CalibrationObservation> group = observations.stream()
                    .filter(observation -> engine.equals(
                            observation.calibrationCase().engine()))
                    .toList();
            appendGroupRow(report, engine, group);
        }

        List<CalibrationObservation> unspecified = observations.stream()
                .filter(observation -> observation.calibrationCase().engine() == null)
                .toList();
        appendGroupRow(report, "unspecified", unspecified);

        report.append('\n');
    }

    private static void appendGroupHeader(StringBuilder report) {
        report.append("| Group | N | TP | FP | TN | FN | Precision | Recall | F1 |\n");
        report.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
    }

    private static void appendGroupRow(
            StringBuilder report,
            String name,
            List<CalibrationObservation> group) {

        BrilliantCalibrationMetrics metrics = metrics(group);

        report.append("| ").append(name)
                .append(" | ").append(metrics.total())
                .append(" | ").append(metrics.truePositives())
                .append(" | ").append(metrics.falsePositives())
                .append(" | ").append(metrics.trueNegatives())
                .append(" | ").append(metrics.falseNegatives())
                .append(" | ").append(BrilliantCalibrationMetrics.percentage(metrics.precision()))
                .append(" | ").append(BrilliantCalibrationMetrics.percentage(metrics.recall()))
                .append(" | ").append(BrilliantCalibrationMetrics.percentage(metrics.f1()))
                .append(" |\n");
    }

    private static BrilliantCalibrationMetrics metrics(
            List<CalibrationObservation> observations) {

        int truePositives = 0;
        int falsePositives = 0;
        int trueNegatives = 0;
        int falseNegatives = 0;

        for (CalibrationObservation observation : observations) {
            switch (observation.outcome()) {
                case "TP" -> truePositives++;
                case "FP" -> falsePositives++;
                case "TN" -> trueNegatives++;
                case "FN" -> falseNegatives++;
                default -> throw new IllegalStateException(
                        "Unknown outcome: " + observation.outcome());
            }
        }

        return new BrilliantCalibrationMetrics(
                truePositives, falsePositives, trueNegatives, falseNegatives);
    }

    private static String ratingBand(CalibrationObservation observation) {
        Integer rating = observation.calibrationCase().rating();
        if (rating == null) {
            return "unknown";
        }
        if (rating < 1000) {
            return "<1000";
        }
        if (rating < 1600) {
            return "1000-1599";
        }
        return "1600+";
    }

    private static String csvField(String value) {
        if (value == null) {
            return "";
        }
        boolean quote = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!quote) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
