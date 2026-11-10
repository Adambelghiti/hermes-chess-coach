package com.hermeschesscoach.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChessReplayTest {

    @Test
    void shouldReplayOpeningMoves() throws Exception {

        MoveList moves = new MoveList();

        moves.loadFromSan("1. e4 e5 2. Nf3 Nc6");

        Board board = new Board();

        for (Move move : moves) {
            board.doMove(move);
        }

        assertEquals(4, moves.size());

        System.out.println(board.getFen());
    }
}