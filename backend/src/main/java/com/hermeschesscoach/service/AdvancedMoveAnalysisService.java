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

        // Preserve the original analysis for brilliant detection.
        if (analysis.expectedPointsLoss() > 0.02
                || analysis.afterExpectedPoints() < 0.45) {

            return createResult(move, analysis, null);
        }

        List<SacrificeCandidate> candidates =
                sacrificeService.detectSacrifices(move);

        if (candidates.isEmpty()) {
            return createResult(move, analysis, null);
        }

        boolean hasPieceSacrifice = candidates.stream()
                .anyMatch(candidate ->
                        candidate.pieceValue() >= 300);

        if (!hasPieceSacrifice) {
            return createResult(move, analysis, null);
        }

        MultiPvResponse alternatives =
                stockfishService.evaluateMultiPv(
                        move.beforeFen(),
                        depth,
                        3
                );

        // Use the original analysis so existing Mockito
        // stubs and brilliant evaluation remain consistent.
        BrilliantMoveResponse brilliant =
                brilliantMoveService.evaluateBrilliantMove(
                        move,
                        analysis,
                        candidates,
                        alternatives
                );

        if (brilliant.brilliant()) {
            return new AnalyzedMoveResponse(
                    move,
                    analysis.withClassification(
                            MoveClassification.BRILLIANT
                    ),
                    brilliant
            );
        }

        return createResult(move, analysis, brilliant);
    }

    private AnalyzedMoveResponse createResult(
            PlayedMove move,
            MoveAnalysisResponse analysis,
            BrilliantMoveResponse brilliant) {

        MoveAnalysisResponse normalized =
                normalizeBestClassification(move, analysis);

        return new AnalyzedMoveResponse(
                move,
                normalized,
                brilliant
        );
    }

    private MoveAnalysisResponse normalizeBestClassification(
            PlayedMove move,
            MoveAnalysisResponse analysis) {

        String engineBestMove = analysis.bestMove();
        String playedMove = move.uci();

        boolean matchesEngine =
                engineBestMove != null
                        && playedMove != null
                        && engineBestMove.equalsIgnoreCase(playedMove);

        // A move cannot be BEST based solely on zero
        // expected-points loss when the engine differs.
        if (analysis.classification() == MoveClassification.BEST
                && !matchesEngine) {

            return analysis.withClassification(
                    MoveClassification.EXCELLENT
            );
        }

        // Promote only high-quality moves.
        // Never override MISTAKE, BLUNDER or other categories.
        if (analysis.classification() == MoveClassification.EXCELLENT
                && matchesEngine
                && analysis.centipawnLoss() != null
                && analysis.centipawnLoss() <= 20
                && analysis.expectedPointsLoss() <= 0.02) {

            return analysis.withClassification(
                    MoveClassification.BEST
            );
        }

        return analysis;
    }
}