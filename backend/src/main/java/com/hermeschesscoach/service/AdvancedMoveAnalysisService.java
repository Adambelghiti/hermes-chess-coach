package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Service
public class AdvancedMoveAnalysisService {

    private final StockfishService stockfishService;
    private final SacrificeDetectionService sacrificeService;
    private final BrilliantMoveService brilliantMoveService;

    public AdvancedMoveAnalysisService(
            StockfishService stockfishService,
            SacrificeDetectionService sacrificeService,
            BrilliantMoveService brilliantMoveService) {

        this.stockfishService = stockfishService;
        this.sacrificeService = sacrificeService;
        this.brilliantMoveService = brilliantMoveService;
    }

    public AnalyzedMoveResponse analyzeAdvancedMove(
            PlayedMove move,
            MoveAnalysisResponse analysis,
            int depth)
            throws IOException, InterruptedException {

        // Skip moves that cannot qualify as brilliant.
        if (analysis.expectedPointsLoss() > 0.02
                || analysis.afterExpectedPoints() < 0.45) {

            return new AnalyzedMoveResponse(move, analysis);
        }

        // Detect potential material sacrifices.
        List<SacrificeCandidate> candidates =
                sacrificeService.detectSacrifices(move);

        if (candidates.isEmpty()) {
            return new AnalyzedMoveResponse(move, analysis);
        }

        boolean hasPieceSacrifice = candidates.stream()
                .anyMatch(candidate -> candidate.pieceValue() >= 300);

        if (!hasPieceSacrifice) {
            return new AnalyzedMoveResponse(move, analysis);
        }

        // Retrieve alternative moves only when necessary.
        MultiPvResponse alternatives =
                stockfishService.evaluateMultiPv(
                        move.beforeFen(),
                        depth,
                        3
                );

        // Apply brilliant move classification rules.
        BrilliantMoveResponse brilliant =
                brilliantMoveService.evaluateBrilliantMove(
                        move,
                        analysis,
                        candidates,
                        alternatives
                );

        // Upgrade the move classification.
        if (brilliant.brilliant()) {

            analysis = analysis.withClassification(
                    MoveClassification.BRILLIANT
            );
        }

        return new AnalyzedMoveResponse(
                move,
                analysis,
                brilliant
        );
    }
}