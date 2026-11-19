package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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

        StockfishService stockfishService =
                new StockfishService(stockfishPath);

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

            System.out.println("----------------------------------------");
        }

        int positives = truePositives + falseNegatives;
        int predicted = truePositives + falsePositives;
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

        if (positives > 0) {
            System.out.printf(
                    "Recall: %.2f%%%n",
                    100.0 * truePositives / positives
            );
        }

        if (predicted > 0 && negatives > 0) {
            System.out.printf(
                    "Precision on labeled sample: %.2f%%%n",
                    100.0 * truePositives / predicted
            );
        }
    }
}