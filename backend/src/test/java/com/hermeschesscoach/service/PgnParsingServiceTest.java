package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.PgnAnalysisResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class PgnParsingServiceTest {

    @Test
    void parsePgn() throws Exception {

        String pgn = """
            [Event "Chess.com"]
            [White "adam3zwa"]
            [Black "Opponent"]
            [Result "1-0"]

            1. e4 {[%clk 0:05:00]} e5
            2. Nf3 Nc6
            3. Bc4 Bc5 1-0
            """;

        PgnParsingService service = new PgnParsingService();

        PgnAnalysisResponse result = service.parse(pgn);

        //  vérifier whitePlayer
        assertEquals("adam3zwa", result.whitePlayer());
        //  vérifier blackPlayer
        assertEquals("Opponent", result.blackPlayer());
        //  vérifier moveCount
        assertEquals(6, result.moveCount());
        // vérifier finalFen
        assertEquals(
                "r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4",
                result.finalFen()
        );
    }

    @Test
    void shouldReturnPositionHistoryFromPgn() throws Exception {

        String pgn = """
        [Event "Chess.com"]
        [White "Adam"]
        [Black "Opponent"]
        [Result "1-0"]

        1. e4 e5 2. Nf3 Nc6 1-0
        """;

        //  Créer PgnParsingService
        PgnParsingService service = new PgnParsingService();
        //  Appeler getPositionHistory(pgn)
        // et stocker le résultat dans une List<String>
        List<String> positions= service.getPositionHistory(pgn);
        //  Vérifier que la liste contient 5 positions
        assertEquals(5, positions.size());
        //  Vérifier la position initiale
        assertEquals(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                positions.getFirst()
        );
        //  Vérifier la position finale
        assertEquals(
                "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
                positions.getLast()
        );
    }
}
