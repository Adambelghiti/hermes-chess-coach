package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import org.springframework.stereotype.Service;

@Service
public class ChessReplayService {

    public String replayMoves(String san) throws Exception {

        MoveList moves = new MoveList();

        moves.loadFromSan(san);

        Board board = new Board();

        for( Move move: moves) {
            board.doMove(move);
        }

        return board.getFen();
    }
}
