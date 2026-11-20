package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.hermeschesscoach.dto.PlayedMove;

/** Anonymous analytical controls, NOT externally verified Chess.com classification labels. */
final class BrilliantPolicyFixtures {
    private BrilliantPolicyFixtures() {}

    static PlayedMove direct() {
        return move("5r1k/6pp/4Q2N/8/8/8/8/K7 w - - 0 1", "e6g8", 1500);
    }

    static PlayedMove unsound() {
        return move("5r1k/6pp/4Q3/8/8/8/8/K7 w - - 0 1", "e6g8", 1500);
    }

    static PlayedMove indirect() {
        return move("2r4k/6pp/8/2N5/2B5/8/5Q2/K7 w - - 0 1", "c5e6", 1500);
    }

    static PlayedMove exchange(Integer rating) {
        return move("7k/8/4b3/5p2/6P1/8/8/K4R2 w - - 0 1", "f1f5", rating);
    }

    static PlayedMove move(String fen, String uci, Integer rating) {
        Board board = new Board();
        board.loadFromFen(fen);
        String color = board.getSideToMove().name();
        var move = board.legalMoves().stream().filter(m -> m.toString().equals(uci)).findFirst().orElseThrow();
        if (!board.doMove(move, true)) throw new AssertionError("Fixture move is not legal");
        return new PlayedMove(1, 1, color, "Analytical control", rating, uci, uci, fen, board.getFen());
    }
}
