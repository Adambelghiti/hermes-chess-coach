package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BrilliantCalibrationBenchmark {

    @Test
    void runCalibration() throws Exception {

        String stockfishPath =
                System.getenv().getOrDefault(
                        "STOCKFISH_PATH",
                        "D:/tools/stockfish/stockfish.exe"
                );

        assertTrue(
                Files.isRegularFile(Path.of(stockfishPath)),
                "Stockfish executable not found"
        );

        Path directory = Path.of(
                "../examples/calibration"
        );

        Path manifest = directory.resolve("cases.csv");

        assertTrue(
                Files.isRegularFile(manifest),
                "Calibration manifest not found"
        );

        int depth = Integer.getInteger(
                "calibration.depth", 15
        );

        AtomicInteger processes = new AtomicInteger();
        StockfishService stockfishService = new StockfishService(stockfishPath) {
            @Override protected Process startEngine() throws java.io.IOException {
                processes.incrementAndGet();
                return super.startEngine();
            }
        };

        ExpectedPointsService pointsService =
                new ExpectedPointsService();

        MaterialEvaluationService materialService =
                new MaterialEvaluationService();

        StaticExchangeService exchangeService =
                new StaticExchangeService(materialService);

        SacrificeDetectionService sacrificeService =
                new SacrificeDetectionService(
                        exchangeService,
                        materialService
                );

        BrilliantMoveService brilliantService =
                new BrilliantMoveService(
                        pointsService,
                        materialService
                );

        AdvancedMoveAnalysisService advancedService =
                new AdvancedMoveAnalysisService(
                        stockfishService,
                        sacrificeService,
                        brilliantService
                );

        GameAnalysisService gameAnalysisService =
                new GameAnalysisService(
                        stockfishService,
                        new MoveAnalysisService(),
                        pointsService
                );

        MoveCalibrationService calibrationService =
                new MoveCalibrationService(
                        new PgnParsingService(
                                new ChessPositionService()
                        ),
                        gameAnalysisService,
                        advancedService
                );

        int truePositives = 0;
        int falsePositives = 0;
        int trueNegatives = 0;
        int falseNegatives = 0;

        List<String> cases =
                Files.readAllLines(manifest);

        for (String row : cases) {

            if (row.isBlank()
                    || row.startsWith("#")
                    || row.startsWith("file,")) {
                continue;
            }

            String[] columns = row.split(",", -1);

            if (columns.length != 3) {
                throw new IllegalArgumentException(
                        "Invalid calibration row: " + row
                );
            }

            String filename = columns[0].trim();
            int ply = Integer.parseInt(columns[1].trim());

            String label = columns[2].trim();

            if (!label.equals("BRILLIANT")
                    && !label.equals("NOT_BRILLIANT")) {

                throw new IllegalArgumentException(
                        "Invalid label: " + label
                );
            }

            boolean expectedBrilliant =
                    label.equals("BRILLIANT");

            String pgn = Files.readString(
                    directory.resolve(filename)
            );

            int processesBefore = processes.get();
            long started = System.nanoTime();
            AnalyzedMoveResponse result =
                    calibrationService.analyzePosition(
                            pgn, ply, depth
                    );

            boolean predictedBrilliant =
                    result.analysis().classification()
                            == MoveClassification.BRILLIANT;

            if (expectedBrilliant && predictedBrilliant) {
                truePositives++;
            } else if (expectedBrilliant) {
                falseNegatives++;
            } else if (predictedBrilliant) {
                falsePositives++;
            } else {
                trueNegatives++;
            }

            System.out.printf(
                    "%s | Ply %d | %s | Expected: %s | Actual: %s%n",
                    filename,
                    ply,
                    result.move().san(),
                    label,
                    result.analysis().classification()
            );

            System.out.println(
                    "Played move: " + result.move().uci()
            );

            System.out.println(
                    "Best move: " + result.analysis().bestMove()
            );

            System.out.println(
                    "Player rating: " + result.move().playerRating()
            );

            System.out.println(
                    "Before evaluation: "
                            + result.analysis().beforeEvaluation()
            );

            System.out.println(
                    "After evaluation: "
                            + result.analysis().afterEvaluation()
            );

            System.out.println(
                    "Before mate: " + result.analysis().beforeMateIn()
            );

            System.out.println(
                    "After mate: " + result.analysis().afterMateIn()
            );

            System.out.println(
                    "Centipawn loss: " + result.analysis().centipawnLoss()
            );

            System.out.println(
                    "Before expected points: "
                            + result.analysis().beforeExpectedPoints()
            );

            System.out.println(
                    "After expected points: "
                            + result.analysis().afterExpectedPoints()
            );

            System.out.println(
                    "Expected points loss: "
                            + result.analysis().expectedPointsLoss()
            );

            System.out.println(
                    "Sacrifice candidates: "
                            + sacrificeService.detectSacrifices(result.move())
            );

            System.out.println(
                    "Brilliant details: " + result.brilliantDetails()
            );
            System.out.printf("Engine processes for case: %d | elapsed ms: %d%n", processes.get() - processesBefore,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));

            System.out.println("----------------------------------------");
        }

        int positives = truePositives + falseNegatives;
        int negatives = trueNegatives + falsePositives;

        assertTrue(
                positives + negatives > 0,
                "No calibration cases found"
        );

        System.out.println("\n=== CALIBRATION RESULTS ===");

        System.out.println("Engine depth: " + depth);
        System.out.println("True positives: " + truePositives);
        System.out.println("False positives: " + falsePositives);
        System.out.println("True negatives: " + trueNegatives);
        System.out.println("False negatives: " + falseNegatives);
        System.out.println("Engine processes total: " + processes.get());

        var metrics = new BrilliantCalibrationMetrics(truePositives, falsePositives, trueNegatives, falseNegatives);
        System.out.println("Samples: " + metrics.total() + " (" + positives + " positive, " + negatives + " negative)");
        System.out.println("Recall: " + BrilliantCalibrationMetrics.percentage(metrics.recall()));
        System.out.println("Precision on labeled sample: " + BrilliantCalibrationMetrics.percentage(metrics.precision()));
        System.out.println("False-positive rate on labeled sample: " + BrilliantCalibrationMetrics.percentage(metrics.falsePositiveRate()));
        System.out.println("Accuracy on labeled sample: " + BrilliantCalibrationMetrics.percentage(metrics.accuracy()));
        System.out.println("Source: user-supplied manifest labels, not revalidated through Chess.com's private classifier.");
        System.out.println("Small development sample, not held-out/general accuracy; excludes analytical policy controls.");
    }
}
