package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.hermeschesscoach.dto.RetainedOfferEvidence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Job-local, two-ply proof of newly created compensation for an existing offer.
 * Does not change SEE or call the engine. Unknown/exhausted proofs fail closed.
 */
final class RetainedOfferSearch {
    // Shared across all retained pieces in one played move, not per candidate.
    // Each move application and legal-move generation consumes one unit.
    static final int MAX_WORK = 512;

    // A safe regain must recover at least a pawn and must improve on the best
    // pre-move regain by at least a pawn, so an unrelated move cannot be credited.
    static final int MIN_MATERIAL_REGAIN = 100;
    static final int MIN_NEW_MATERIAL_REGAIN = 100;
    private static final int MAX_REGAIN_TARGETS = 8;

    private final Board before = new Board();
    private final Board after = new Board();
    private final StaticExchangeService exchangeService;
    private final int maxWork;
    private int work;
    private List<Move> beforeMoves;
    private List<Move> afterMoves;

    RetainedOfferSearch(String beforeOpponentFen, String afterFen) {
        this(beforeOpponentFen, afterFen, MAX_WORK);
    }

    RetainedOfferSearch(String beforeOpponentFen, String afterFen, int maxWork) {
        this(beforeOpponentFen, afterFen, maxWork,
                new StaticExchangeService(new MaterialEvaluationService()));
    }

    RetainedOfferSearch(String beforeOpponentFen, String afterFen, int maxWork,
            StaticExchangeService exchangeService) {
        if (maxWork < 0) throw new IllegalArgumentException("Search budget must not be negative");
        before.loadFromFen(beforeOpponentFen);
        after.loadFromFen(afterFen);
        this.maxWork = maxWork;
        this.exchangeService = exchangeService;
    }

    /** Mate-only proof on one square, preserving the original retained-offer path. */
    List<RetainedOfferEvidence> find(Square target) throws InterruptedException {
        return find(target, target, true, false);
    }

    /**
     * General proof. Moved pieces compare their origin and destination squares;
     * material regain is only accepted when it is new and at least a pawn.
     */
    List<RetainedOfferEvidence> find(
            Square beforeTarget,
            Square afterTarget,
            boolean requireSameCaptureSet,
            boolean allowMaterialRegain) throws InterruptedException {

        ReviewExecution.checkpoint();
        // The hypothetical opponent turn must not start with its king in check.
        // Do not compare against an impossible pre-move acceptance position.
        if (before.isKingAttacked()) return List.of();
        try {
            if (beforeMoves == null) beforeMoves = legalMoves(before);
            if (afterMoves == null) afterMoves = legalMoves(after);
            List<Move> previousCaptures = captures(beforeMoves, beforeTarget);
            List<Move> captures = captures(afterMoves, afterTarget);

            // The piece must have been capturable before and remain capturable
            // now. For unmoved pieces the acceptance choices must also match.
            if (captures.isEmpty() || previousCaptures.isEmpty()) return List.of();
            if (requireSameCaptureSet && !captures.equals(previousCaptures)) return List.of();

            int beforeRegain = 0;
            for (Move previous : previousCaptures) {
                // Pre-existing mate compensation invalidates the proof.
                if (matingReply(before, previous) != null) return List.of();
                if (allowMaterialRegain) {
                    beforeRegain = Math.max(beforeRegain, bestMaterialRegain(before, previous));
                }
            }

            List<RetainedOfferEvidence> evidence = new ArrayList<>();
            for (Move capture : captures) {
                String reply = matingReply(after, capture);
                if (reply != null) {
                    evidence.add(new RetainedOfferEvidence(capture.toString(), reply));
                    continue;
                }
                if (!allowMaterialRegain) return List.of();
                int regain = bestMaterialRegain(after, capture);
                if (regain < MIN_MATERIAL_REGAIN
                        || regain < beforeRegain + MIN_NEW_MATERIAL_REGAIN) {
                    return List.of();
                }
                evidence.add(new RetainedOfferEvidence(capture.toString(), null, regain));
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

    /**
     * Best safe material regain for the side to move after an acceptance.
     * SEE on each distinct capture target already accounts for recaptures.
     */
    private int bestMaterialRegain(Board board, Move acceptance) throws InterruptedException {
        play(board, acceptance);
        try {
            int best = 0;
            Set<Square> targets = new HashSet<>();
            for (Move reply : legalMoves(board)) {
                Square target = reply.getTo();
                if (target == Square.NONE || board.getPiece(target) == Piece.NONE) continue;
                if (!targets.add(target)) continue;
                if (targets.size() > MAX_REGAIN_TARGETS) break;
                best = Math.max(best, Math.max(0,
                        exchangeService.evaluateExchange(board.getFen(), target)));
            }
            return best;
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
