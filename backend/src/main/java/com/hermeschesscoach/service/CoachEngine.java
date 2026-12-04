package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.StockfishEvaluationResponse;

import java.io.IOException;

/** Minimal engine seam so practice games can be tested without Stockfish. */
public interface CoachEngine {

    StockfishEvaluationResponse evaluate(String fen, int depth) throws IOException, InterruptedException;
}
