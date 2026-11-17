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

    public GameAnalysisService(
            StockfishService stockfishService,
            MoveAnalysisService moveAnalysisService) {

        this.stockfishService = stockfishService;
        this.moveAnalysisService = moveAnalysisService;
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

        // Handle mate scores separately.
        if (before.centipawns() == null
                || after.centipawns() == null) {

            return new MoveAnalysisResponse(
                    before.bestMove(),
                    before.centipawns(),
                    after.centipawns(),
                    null,
                    null
            );
        }

        // Calculate and classify the centipawn loss.
        int loss = moveAnalysisService.calculateCentipawnLoss(
                before.centipawns(),
                after.centipawns()
        );

        MoveClassification classification =
                moveAnalysisService.classifyMove(loss);

        return new MoveAnalysisResponse(
                before.bestMove(),
                before.centipawns(),
                after.centipawns(),
                loss,
                classification
        );
    }
}