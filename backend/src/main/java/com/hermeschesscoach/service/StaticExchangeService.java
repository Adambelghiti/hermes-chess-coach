package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import org.springframework.stereotype.Service;

@Service
public class StaticExchangeService {

    private final MaterialEvaluationService materialService;

    public StaticExchangeService(
            MaterialEvaluationService materialService) {

        this.materialService = materialService;
    }

    public int evaluateExchange(String fen, Square target) throws InterruptedException {

        ReviewExecution.checkpoint();

        Board board = new Board();
        board.loadFromFen(fen);

        return bestCaptureGain(board, target);
    }

    private int getPieceValue(Piece piece) {

        if (piece == Piece.NONE) {
            return 0;
        }

        return materialService.getPieceValue(
                piece.getFenSymbol().charAt(0)
        );
    }

    private int bestCaptureGain(Board board, Square target) throws InterruptedException {

        ReviewExecution.checkpoint();

        Piece capturedPiece = board.getPiece(target);

        if (capturedPiece == Piece.NONE) {
            return 0;
        }

        int bestGain = 0;

        // Examine every legal capture on the target square.
        for (Move move : board.legalMoves()) {

            ReviewExecution.checkpoint();

            if (move.getTo() != target) {
                continue;
            }

            if (capturedPiece.getPieceSide()
                    == board.getSideToMove()) {
                continue;
            }

            int capturedValue =
                    getPieceValue(capturedPiece);

            int promotionGain = 0;

            if (move.getPromotion() != Piece.NONE) {
                promotionGain =
                        getPieceValue(move.getPromotion()) - 100;
            }

            // Temporarily play the capture.
            if (!board.doMove(move)) {
                continue;
            }

            int opponentGain;

            try {
                // Calculate the opponent's best recapture.
                opponentGain = bestCaptureGain(
                        board, target
                );
            } finally {
                // Restore the position after exploring the move.
                board.undoMove();
            }

            int netGain =
                    capturedValue + promotionGain - opponentGain;

            // Keep the most profitable exchange.
            bestGain = Math.max(bestGain, netGain);
        }

        return bestGain;
    }
}
