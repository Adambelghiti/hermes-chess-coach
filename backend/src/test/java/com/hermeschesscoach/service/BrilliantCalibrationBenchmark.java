package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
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

        Path manifest = Path.of(System.getProperty(
                "calibration.manifest",
                "../examples/calibration/cases.csv"
        ));

        Path directory = manifest.toAbsolutePath().getParent();

        assertTrue(
                Files.isRegularFile(manifest),
                "Calibration manifest not found: " + manifest
        );

        int depth = Integer.getInteger(
                "calibration.depth", 15
        );

        int verificationDepth = Integer.getInteger(
                "calibration.verificationDepth", 18
        );

        Path reportDirectory = Path.of(System.getProperty(
                "calibration.reportDir",
                "target/calibration"
        ));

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
                        brilliantService,
                        verificationDepth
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

        List<CalibrationCase> cases =
                CalibrationManifest.parse(Files.readAllLines(manifest));

        assertFalse(cases.isEmpty(), "No calibration cases found");

        List<CalibrationObservation> observations = new ArrayList<>();

        for (CalibrationCase calibrationCase : cases) {

            Path pgnPath = directory.resolve(calibrationCase.fileName());

            assertTrue(
                    Files.isRegularFile(pgnPath),
                    "Calibration PGN not found: " + pgnPath
            );

            String pgn = Files.readString(pgnPath);

            int processesBefore = processes.get();
            long started = System.nanoTime();

            AnalyzedMoveResponse result =
                    calibrationService.analyzePosition(
                            pgn, calibrationCase.ply(), depth
                    );

            long elapsedMillis =
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

            CalibrationObservation observation = new CalibrationObservation(
                    calibrationCase,
                    result.move().san(),
                    result.move().uci(),
                    result.analysis().classification(),
                    result.analysis().expectedPointsLoss(),
                    result.analysis().centipawnLoss() == null
                            ? 0
                            : result.analysis().centipawnLoss(),
                    elapsedMillis
            );

            observations.add(observation);

            System.out.printf(
                    "%s | %s | Ply %d | %s | Expected: %s | Actual: %s | %s%n",
                    calibrationCase.caseId(),
                    calibrationCase.fileName(),
                    calibrationCase.ply(),
                    observation.san(),
                    calibrationCase.label(),
                    observation.classification(),
                    observation.outcome()
            );

            System.out.println("Best move: " + result.analysis().bestMove());
            System.out.println("Player rating: " + result.move().playerRating());
            System.out.println("Expected points loss: " + result.analysis().expectedPointsLoss());
            System.out.println("Centipawn loss: " + result.analysis().centipawnLoss());
            System.out.println("Sacrifice candidates: " + sacrificeService.detectSacrifices(result.move()));
            System.out.println("Brilliant details: " + result.brilliantDetails());
            System.out.printf("Engine processes for case: %d | elapsed ms: %d%n",
                    processes.get() - processesBefore, elapsedMillis);
            System.out.println("----------------------------------------");
        }

        String markdown = CalibrationReport.markdown(manifest, depth, observations);
        String csv = CalibrationReport.csv(observations);

        CalibrationReport.write(reportDirectory.resolve("report.md"), markdown);
        CalibrationReport.write(reportDirectory.resolve("observations.csv"), csv);

        System.out.println("\n=== CALIBRATION RESULTS ===");
        System.out.println("Engine depth: " + depth);
        System.out.println("Targeted verification depth: " + verificationDepth);
        System.out.println("Engine processes total: " + processes.get());
        System.out.println("Report: " + reportDirectory.resolve("report.md").toAbsolutePath());
        System.out.println("Per-case CSV: " + reportDirectory.resolve("observations.csv").toAbsolutePath());
        System.out.print(markdown);
    }
}
