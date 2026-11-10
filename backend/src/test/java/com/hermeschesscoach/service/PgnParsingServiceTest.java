package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.PgnAnalysisResponse;
import org.junit.jupiter.api.Test;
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

        // TODO : vérifier whitePlayer
        assertEquals("adam3zwa", result.whitePlayer());
        // TODO : vérifier blackPlayer
        assertEquals("Opponent", result.blackPlayer());
        // TODO : vérifier moveCount
        assertEquals(6, result.moveCount());
        // TODO : vérifier finalFen
        assertEquals(
                "r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4",
                result.finalFen()
        );
    }
}
