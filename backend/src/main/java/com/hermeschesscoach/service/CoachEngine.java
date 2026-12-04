package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;

import java.io.IOException;
import java.util.List;

/** Minimal engine seam so practice games and puzzles can be tested without Stockfish. */
public interface CoachEngine {

    StockfishEvaluationResponse evaluate(String fen, int depth) throws IOException, InterruptedException;

    /**
     * Returns the engine's preferred line. Implementations that can search
     * multiple variations should override this; the default keeps the seam
     * usable by simple one-move fakes and keeps practice games unchanged.
     */
    default MultiPvResponse analyzeLines(String fen, int depth, int variations)
            throws IOException, InterruptedException {
        StockfishEvaluationResponse best = evaluate(fen, depth);
        return new MultiPvResponse(best.bestMove(), List.of(new EngineLine(
                1, best.depth(), best.centipawns(), best.mateIn(),
                best.bestMove() == null ? List.of() : List.of(best.bestMove()))));
    }
}
