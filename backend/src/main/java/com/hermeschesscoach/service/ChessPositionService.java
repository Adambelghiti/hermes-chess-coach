package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChessPositionService {

    public List<String> getPositionHistory(String san) throws Exception {

        // Parse the SAN notation into a move list.
        MoveList moves = new MoveList();
        moves.loadFromSan(san);

        // Reuse the method that handles move replay.
        return getPositionHistory(moves);
    }

    public List<String> getPositionHistory(MoveList moves) {

        // Start from the PGN's setup, including side to move and move counters.
        Board board = new Board();
        board.loadFromFen(moves.getStartFen());
        List<String> positions = new ArrayList<>();
        // Store the initial FEN before applying moves.
        positions.add(board.getFen());
        // Replay each move and save the resulting FEN.
        for (Move move : moves) {
            board.doMove(move);
            positions.add(board.getFen());
        }
        // Return the complete position history.
        return positions;
    }
}
