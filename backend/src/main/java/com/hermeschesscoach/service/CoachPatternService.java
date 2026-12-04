package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Cheap, deterministic tactical labels for flagged moves. These are heuristics
 * (static exchange, board geometry), not a full tactical-motif classifier.
 */
@Service
public class CoachPatternService {

    private final StaticExchangeService staticExchange;

    public CoachPatternService(StaticExchangeService staticExchange) {
        this.staticExchange = staticExchange;
    }

    public List<String> detect(String beforeFen, String afterFen, String uci,
            String piece, int moveNumber) {
        List<String> patterns = new ArrayList<>();
        try {
            String to = uci.substring(2, 4);
            Square target = Square.valueOf(to.toUpperCase(java.util.Locale.ROOT));

            if (!"KING".equals(piece) && staticExchange.evaluateExchange(afterFen, target) > 0) {
                patterns.add("HANGING_PIECE");
            }

            Board before = new Board();
            before.loadFromFen(beforeFen);
            int bestAvailable = 0;
            for (Move legal : before.legalMoves()) {
                Piece captured = before.getPiece(legal.getTo());
                if (captured == Piece.NONE) {
                    continue;
                }
                bestAvailable = Math.max(bestAvailable,
                        staticExchange.evaluateExchange(beforeFen, legal.getTo()));
            }
            int playedGain = staticExchange.evaluateExchange(beforeFen, target);
            if (bestAvailable > 0 && playedGain < bestAvailable) {
                patterns.add("MISSED_CAPTURE");
            }

            if ("QUEEN".equals(piece) && moveNumber <= 10) {
                patterns.add("QUEEN_EARLY");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException malformed) {
            // Pattern detection is best-effort and must never fail an import.
        }
        return List.copyOf(patterns);
    }
}
