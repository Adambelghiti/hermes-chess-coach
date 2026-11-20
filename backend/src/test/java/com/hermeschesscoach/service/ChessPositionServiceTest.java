package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.github.bhlangonijr.chesslib.move.MoveList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChessPositionServiceTest {

    @ParameterizedTest
    @ValueSource(strings = {"w", "b"})
    void shouldPreserveEmptyCustomStartingPosition(String side) {
        String fen = "7k/8/8/8/8/8/8/K7 " + side + " - - 7 10";
        assertEquals(List.of(fen), new ChessPositionService().getPositionHistory(new MoveList(fen)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"w", "b"})
    void shouldReplayMovesFromCustomStartingPosition(String side) throws Exception {
        String fen = "7k/8/8/8/8/8/8/K7 " + side + " - - 7 10";
        MoveList moves = new MoveList(fen);
        moves.loadFromSan(side.equals("b") ? "Kh7 Kb2" : "Kb2 Kh7");

        assertEquals(List.of(fen,
                side.equals("b") ? "8/7k/8/8/8/8/8/K7 w - - 8 11" : "7k/8/8/8/8/8/1K6/8 b - - 8 10",
                side.equals("b") ? "8/7k/8/8/8/8/1K6/8 b - - 9 11" : "8/7k/8/8/8/8/1K6/8 w - - 9 11"),
                new ChessPositionService().getPositionHistory(moves));
    }

    @Test
    void shouldReturnAllPositions() throws Exception {

        // TODO 10 : Créer ChessPositionService
        ChessPositionService chessPositionService = new ChessPositionService();
        // TODO 11 : Appeler getPositionHistory()
        // avec "1. e4 e5 2. Nf3 Nc6"
        List<String> positions =chessPositionService.getPositionHistory("1. e4 e5 2. Nf3 Nc6");
        // TODO 12 : Vérifier que la liste contient
        // exactement 5 positions
        assertEquals(5, positions.size());
        // TODO 13 : Vérifier le FEN initial
        assertEquals(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                positions.getFirst()
        );
        // TODO 14 : Vérifier le FEN final
        assertEquals(
                "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
                positions.getLast()
        );
    }
}
