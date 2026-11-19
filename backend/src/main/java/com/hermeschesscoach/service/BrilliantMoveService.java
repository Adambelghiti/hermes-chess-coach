package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.BrilliantMoveResponse;
import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MaterialEvaluationResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.MultiPvResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.SacrificeCandidate;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class BrilliantMoveService {

    private static final double MAX_POINTS_LOSS = 0.02;
    private static final double MIN_AFTER_POINTS = 0.45;
    private static final double WINNING_ALTERNATIVE = 0.95;

    private final ExpectedPointsService expectedPointsService;
    private final MaterialEvaluationService materialService;

    public BrilliantMoveService(
            ExpectedPointsService expectedPointsService,
            MaterialEvaluationService materialService) {

        this.expectedPointsService = expectedPointsService;
        this.materialService = materialService;
    }

    private int getMinimumSacrifice(Integer rating) {

        // Use a conservative threshold when rating is unknown.
        if (rating == null) {
            return 200;
        }

        if (rating < 1000) {
            return 100;
        }

        if (rating < 1600) {
            return 150;
        }

        return 200;
    }

    private int calculateImmediateMaterialGain(
            PlayedMove move) {

        MaterialEvaluationResponse before =
                materialService.evaluateMaterial(move.beforeFen());

        MaterialEvaluationResponse after =
                materialService.evaluateMaterial(move.afterFen());

        // Calculate the material balance from the player's perspective.
        int balanceChange =
                after.balance() - before.balance();

        return move.color().equals("WHITE")
                ? balanceChange
                : -balanceChange;
    }

    private int findLargestSacrifice(
            List<SacrificeCandidate> candidates) {

        int largestSacrifice = 0;

        for (SacrificeCandidate candidate : candidates) {

            // Ignore pawn-only sacrifices.
            if (candidate.pieceValue() < 300) {
                continue;
            }

            largestSacrifice = Math.max(
                    largestSacrifice,
                    candidate.sacrificeValue()
            );
        }

        return largestSacrifice;
    }

    private double calculateLinePoints(EngineLine line) {

        StockfishEvaluationResponse evaluation =
                new StockfishEvaluationResponse(
                        line.moves().getFirst(),
                        line.centipawns(),
                        line.mateIn(),
                        line.depth()
                );

        return expectedPointsService
                .calculateExpectedPoints(evaluation);
    }

    public BrilliantMoveResponse evaluateBrilliantMove(
            PlayedMove move,
            MoveAnalysisResponse analysis,
            List<SacrificeCandidate> candidates,
            MultiPvResponse alternatives) {

        // Calculate the net material offered.
        int largestSacrifice =
                findLargestSacrifice(candidates);

        int immediateGain =
                calculateImmediateMaterialGain(move);

        int netSacrifice = Math.max(
                0,
                largestSacrifice - Math.max(0, immediateGain)
        );

        int minimumSacrifice =
                getMinimumSacrifice(move.playerRating());

        if (netSacrifice < minimumSacrifice) {
            return new BrilliantMoveResponse(
                    false,
                    "Insufficient material sacrifice",
                    netSacrifice
            );
        }

        // Require a move that is close to the engine's best choice.
        if (analysis.expectedPointsLoss() > MAX_POINTS_LOSS) {
            return new BrilliantMoveResponse(
                    false,
                    "The move is not close enough to the best move",
                    netSacrifice
            );
        }

        // Reject unsound sacrifices.
        if (analysis.afterExpectedPoints() < MIN_AFTER_POINTS) {
            return new BrilliantMoveResponse(
                    false,
                    "The sacrifice leaves a bad position",
                    netSacrifice
            );
        }

        // Require reliable alternative move information.
        if (alternatives == null
                || alternatives.lines().size() < 2
                || alternatives.lines().stream().anyMatch(
                line -> line.moves().isEmpty()
                        || line.depth() != alternatives
                        .lines().getFirst().depth()
                        || (line.centipawns() == null
                        && line.mateIn() == null)
        )) {

            return new BrilliantMoveResponse(
                    false,
                    "Insufficient alternative move information",
                    netSacrifice
            );
        }

        double bestAlternativePoints = 0.0;

        // Find the strongest alternative to the played move.
        for (EngineLine line : alternatives.lines()) {

            String alternativeMove =
                    line.moves().getFirst();

            if (alternativeMove.equals(move.uci())) {
                continue;
            }

            double points = calculateLinePoints(line);

            bestAlternativePoints = Math.max(
                    bestAlternativePoints,
                    points
            );
        }

        // Reject unnecessary sacrifices in winning positions.
        if (bestAlternativePoints >= WINNING_ALTERNATIVE) {
            return new BrilliantMoveResponse(
                    false,
                    "An alternative move was already winning",
                    netSacrifice
            );
        }

        return new BrilliantMoveResponse(
                true,
                "Sound material sacrifice",
                netSacrifice
        );
    }
}