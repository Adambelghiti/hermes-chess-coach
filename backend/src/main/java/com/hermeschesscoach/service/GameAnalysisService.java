package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
public class GameAnalysisService {

    private final StockfishService stockfishService;
    private final MoveAnalysisService moveAnalysisService;
    private final ExpectedPointsService expectedPointsService;

    public GameAnalysisService(
            StockfishService stockfishService,
            MoveAnalysisService moveAnalysisService,
            ExpectedPointsService expectedPointsService) {

        this.stockfishService = stockfishService;
        this.moveAnalysisService = moveAnalysisService;
        this.expectedPointsService = expectedPointsService;
    }

    public MoveAnalysisResponse analyzeMove(
            String beforeFen,
            String afterFen,
            int depth)
            throws IOException, InterruptedException {

        // Evaluate both positions.
        StockfishEvaluationResponse before =
                stockfishService.evaluate(beforeFen, depth);

        StockfishEvaluationResponse after =
                stockfishService.evaluate(afterFen, depth);

        // Analyze the existing evaluations.
        return analyzeEvaluations(before, after);
    }

    public MoveAnalysisResponse analyzeEvaluations(
            StockfishEvaluationResponse before,
            StockfishEvaluationResponse after) {

        Integer centipawnLoss = null;

        // Calculate CPL when both evaluations contain centipawns.
        if (before.centipawns() != null
                && after.centipawns() != null) {

            centipawnLoss =
                    moveAnalysisService.calculateCentipawnLoss(
                            before.centipawns(),
                            after.centipawns()
                    );
        }

        // Calculate expected points for the player.
        double beforePoints =
                expectedPointsService.calculateExpectedPoints(before);

        // Convert the opponent's expected points.
        double afterPoints =
                1.0 - expectedPointsService.calculateExpectedPoints(after);

        // Calculate expected points loss.
        double pointsLoss = Math.max(0.0, beforePoints - afterPoints);

        // Classify the move using the new model.
        MoveClassification classification =
                moveAnalysisService.classifyExpectedPointsLoss(pointsLoss);

        return new MoveAnalysisResponse(
                before.bestMove(),
                before.centipawns(),
                after.centipawns(),
                before.mateIn(),
                after.mateIn(),
                centipawnLoss,
                beforePoints,
                afterPoints,
                pointsLoss,
            classification
    );
    }
}