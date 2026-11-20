package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.hermeschesscoach.dto.RetainedOfferEvidence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Job-local, two-ply proof of newly created compensation for an existing offer.
 * Does not change SEE or call the engine. Unknown/exhausted proofs fail closed.
 */
final class RetainedOfferSearch {
    // Shared across all retained pieces in one played move, not per candidate.
    // Each move application and legal-move generation consumes one unit.
    static final int MAX_WORK = 512;

    private final Board before = new Board();
    private final Board after = new Board();
    private final int maxWork;
    private int work;
    private List<Move> beforeMoves;
    private List<Move> afterMoves;

    RetainedOfferSearch(String beforeOpponentFen, String afterFen) {
        this(beforeOpponentFen, afterFen, MAX_WORK);
    }

    RetainedOfferSearch(String beforeOpponentFen, String afterFen, int maxWork) {
        if (maxWork < 0) throw new IllegalArgumentException("Search budget must not be negative");
        before.loadFromFen(beforeOpponentFen);
        after.loadFromFen(afterFen);
        this.maxWork = maxWork;
    }

    List<RetainedOfferEvidence> find(Square target) throws InterruptedException {
        ReviewExecution.checkpoint();
        // The hypothetical opponent turn must not start with its king in check.
        // Do not compare against an impossible pre-move acceptance position.
        if (before.isKingAttacked()) return List.of();
        try {
            if (beforeMoves == null) beforeMoves = legalMoves(before);
            if (afterMoves == null) afterMoves = legalMoves(after);
            List<Move> previousCaptures = captures(beforeMoves, target);
            List<Move> captures = captures(afterMoves, target);

            // Same piece, same legal acceptance choices. In particular, never
            // certify just one losing capture while another acceptance is safe.
            if (captures.isEmpty() || !captures.equals(previousCaptures)) return List.of();

            List<RetainedOfferEvidence> evidence = new ArrayList<>();
            for (Move capture : captures) {
                if (matingReply(before, capture) != null) return List.of();
                String reply = matingReply(after, capture);
                if (reply == null) return List.of();
                evidence.add(new RetainedOfferEvidence(capture.toString(), reply));
            }
            return List.copyOf(evidence);
        } catch (BudgetExhausted exhausted) {
            // No partial certificate: every legal acceptance must be proved.
            return List.of();
        }
    }

    private List<Move> captures(List<Move> moves, Square target) {
        return moves.stream().filter(move -> move.getTo() == target).toList();
    }

    private String matingReply(Board board, Move capture) throws InterruptedException {
        play(board, capture);
        try {
            // Search all legal replies, not only recaptures on the offer square.
            for (Move reply : legalMoves(board)) {
                play(board, reply);
                try {
                    if (board.isKingAttacked() && legalMoves(board).isEmpty()) {
                        return reply.toString();
                    }
                } finally {
                    board.undoMove();
                }
            }
            return null;
        } finally {
            board.undoMove();
        }
    }

    private List<Move> legalMoves(Board board) throws InterruptedException {
        spend();
        List<Move> moves = board.legalMoves();
        ReviewExecution.checkpoint();
        return moves.stream().sorted(Comparator.comparing(Move::toString)).toList();
    }

    private void play(Board board, Move move) throws InterruptedException {
        spend();
        // All moves originate from legalMoves(); doMove alone is not a legality test.
        if (!board.doMove(move, true)) throw new IllegalStateException("Legal move could not be applied");
    }

    private void spend() throws InterruptedException {
        ReviewExecution.checkpoint();
        if (work >= maxWork) throw new BudgetExhausted();
        work++;
    }

    int workUsed() {
        return work;
    }

    private static final class BudgetExhausted extends RuntimeException {}
}
