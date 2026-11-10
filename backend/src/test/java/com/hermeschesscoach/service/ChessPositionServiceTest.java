package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChessPositionServiceTest {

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