package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Service
public class AdvancedMoveAnalysisService {

    private static final int MAX_VERIFICATION_DEPTH = 20;

    private final StockfishService stockfishService;
    private final SacrificeDetectionService sacrificeService;
    private final BrilliantMoveService brilliantMoveService;
    private final int verificationDepth;

    /** Legacy/test constructor: no targeted verification beyond the requested depth. */
    public AdvancedMoveAnalysisService(
            StockfishService stockfishService,
            SacrificeDetectionService sacrificeService,
            BrilliantMoveService brilliantMoveService) {

        this(stockfishService, sacrificeService, brilliantMoveService, 0);
    }

    @Autowired
    public AdvancedMoveAnalysisService(
            StockfishService stockfishService,
            SacrificeDetectionService sacrificeService,
            BrilliantMoveService brilliantMoveService,
            @Value("${brilliant.verification-depth:18}") int verificationDepth) {

        if (verificationDepth < 0 || verificationDepth > MAX_VERIFICATION_DEPTH) {
            throw new IllegalArgumentException(
                    "Brilliant verification depth must be between 0 and 20");
        }

        this.stockfishService = stockfishService;
        this.sacrificeService = sacrificeService;
        this.brilliantMoveService = brilliantMoveService;
        this.verificationDepth = verificationDepth;
    }

    public AnalyzedMoveResponse analyzeAdvancedMove(
            PlayedMove move,
            MoveAnalysisResponse analysis,
            int depth)
            throws IOException, InterruptedException {

        // Independent quality cannot veto a legally proved tactical offer before comparison.
        // Moves without that proof keep the original quality gates and classification.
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

        // Only a verified mate-in-one bypasses the independent quality gates.
        // Material-regain evidence is weaker and keeps those gates.
        boolean verifiedTactics = candidates.stream()
                .flatMap(candidate -> candidate.retainedOfferEvidence().stream())
                .anyMatch(RetainedOfferEvidence::mating);

        int targetedDepth = targetedDepth(depth);

        if (targetedDepth > depth) {
            BrilliantRootComparison.Result comparison =
                    new BrilliantRootComparison(stockfishService)
                            .compare(move, analysis, targetedDepth);

            if (comparison.quality() != null) {
                return evaluateBrilliantMove(
                        move,
                        analysis,
                        candidates,
                        comparison.quality(),
                        comparison.alternatives());
            }

            // A verified mating offer must not be downgraded from a failed deeper
            // frame. Material-regain candidates fall back to the requested depth.
            if (verifiedTactics) {
                return createResult(move, analysis, null);
            }
        }

        MoveAnalysisResponse quality = analysis;
        MultiPvResponse alternatives;

        if (verifiedTactics) {
            BrilliantRootComparison.Result comparison =
                    new BrilliantRootComparison(stockfishService)
                            .compare(move, analysis, depth);

            if (comparison.quality() == null) {
                return createResult(move, analysis, null);
            }

            quality = comparison.quality();
            alternatives = comparison.alternatives();
        } else {
            if (analysis.expectedPointsLoss() > 0.02
                    || analysis.afterExpectedPoints() < 0.45) {
                return createResult(move, analysis, null);
            }
            alternatives = stockfishService.evaluateMultiPv(
                    move.beforeFen(), depth, 3);
        }

        return evaluateBrilliantMove(
                move, analysis, candidates, quality, alternatives);
    }

    private int targetedDepth(int requestedDepth) {
        return verificationDepth > requestedDepth
                ? Math.min(MAX_VERIFICATION_DEPTH, verificationDepth)
                : requestedDepth;
    }

    private AnalyzedMoveResponse evaluateBrilliantMove(
            PlayedMove move,
            MoveAnalysisResponse analysis,
            List<SacrificeCandidate> candidates,
            MoveAnalysisResponse quality,
            MultiPvResponse alternatives) {

        // Common-root quality is evidence for Brilliant only; keep ordinary metrics unchanged.
        BrilliantMoveResponse brilliant =
                brilliantMoveService.evaluateBrilliantMove(
                        move,
                        quality,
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
