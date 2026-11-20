package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Brilliant-only quality evidence. Never replaces ordinary move analysis or its loss statistics. */
final class BrilliantRootComparison {
    private final StockfishService engine;
    private final ExpectedPointsService points = new ExpectedPointsService();

    BrilliantRootComparison(StockfishService engine) {
        this.engine = engine;
    }

    record Result(MoveAnalysisResponse quality, MultiPvResponse alternatives, int depth, int searches, String reason) {}

    Result compare(PlayedMove move, MoveAnalysisResponse independent, int depth)
            throws IOException, InterruptedException {
        ReviewExecution.checkpoint();
        MultiPvResponse roots = engine.evaluateMultiPv(move.beforeFen(), depth, 3);
        if (!RootMoveValidation.complete(move.beforeFen(), roots, depth, 3, List.of())) {
            return new Result(null, roots, depth, 1, "Incomplete or invalid initial roots");
        }
        EngineLine played = playedLine(roots, move.uci());
        int searches = 1;
        int comparedDepth = depth;
        if (played == null || disagrees(independent, roots, played)) {
            List<String> selected = new ArrayList<>(roots.lines().stream().map(line -> line.moves().getFirst()).toList());
            if (!selected.contains(move.uci())) selected.add(move.uci());
            String independentBest = independent.bestMove();
            if (independentBest != null && !selected.contains(independentBest)
                    && RootMoveValidation.legalRoots(move.beforeFen()).contains(independentBest)) {
                selected.add(independentBest);
            }
            selected = selected.stream().sorted().toList();
            comparedDepth = Math.min(20, depth + 2);
            ReviewExecution.checkpoint();
            roots = engine.evaluateRootMoves(move.beforeFen(), comparedDepth, selected);
            searches++;
            if (!RootMoveValidation.complete(move.beforeFen(), roots, comparedDepth, selected.size(), selected)) {
                return new Result(null, roots, comparedDepth, searches, "Incomplete or invalid targeted roots");
            }
            played = playedLine(roots, move.uci());
        }
        ReviewExecution.checkpoint();
        if (played == null) return new Result(null, roots, comparedDepth, searches, "Missing played root");
        EngineLine best = roots.lines().getFirst();
        double bestPoints = linePoints(best);
        double playedPoints = linePoints(played);
        double loss = Math.max(0.0, bestPoints - playedPoints);
        Integer cpLoss = best.centipawns() != null && played.centipawns() != null
                ? (int) Math.min(Integer.MAX_VALUE, Math.max(0L, (long) best.centipawns() - played.centipawns())) : null;
        MoveAnalysisResponse quality = new MoveAnalysisResponse(roots.bestMove(), best.centipawns(),
                negate(played.centipawns()), best.mateIn(), negate(played.mateIn()), cpLoss,
                bestPoints, playedPoints, loss, independent.classification());
        return new Result(quality, roots, best.depth(), searches, "Completed common-root comparison");
    }

    private boolean disagrees(MoveAnalysisResponse independent, MultiPvResponse roots, EngineLine played) {
        double best = linePoints(roots.lines().getFirst());
        double after = linePoints(played);
        return !roots.bestMove().equals(independent.bestMove())
                || Math.abs(best - independent.beforeExpectedPoints()) > 0.02
                || Math.abs(after - independent.afterExpectedPoints()) > 0.02
                || Math.abs(Math.max(0.0, best - after) - independent.expectedPointsLoss()) > 0.02;
    }

    private EngineLine playedLine(MultiPvResponse roots, String move) {
        return roots.lines().stream().filter(line -> line.moves().getFirst().equals(move)).findFirst().orElse(null);
    }

    private double linePoints(EngineLine line) {
        return points.calculateExpectedPoints(new StockfishEvaluationResponse(
                line.moves().getFirst(), line.centipawns(), line.mateIn(), line.depth()));
    }

    private Integer negate(Integer score) {
        return score == null ? null : -score;
    }
}
