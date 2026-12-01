package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.PgnAnalysisResponse;
import org.junit.jupiter.api.Test;

import com.hermeschesscoach.dto.PlayedMove;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PgnParsingServiceTest {

    private final ChessPositionService chessPositionService =
            new ChessPositionService();

    private final PgnParsingService service =
            new PgnParsingService(chessPositionService);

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

        ChessPositionService chessPositionService = new ChessPositionService();
        PgnParsingService service = new PgnParsingService(chessPositionService);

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
        ChessPositionService chessPositionService = new ChessPositionService();
        PgnParsingService service = new PgnParsingService(chessPositionService);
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

    @Test
    void shouldExtractPlayedMoves() throws Exception {

        String pgn = """
            [Event "Test Game"]
            [White "Player1"]
            [Black "Player2"]
            [WhiteElo "1500"]
            [BlackElo "1650"]
            [Result "*"]

            1. e4 e5 2. Nf3 Nc6 *
            """;

        List<PlayedMove> moves =
                service.getPlayedMoves(pgn);

        assertEquals(4, moves.size());

        PlayedMove firstMove = moves.getFirst();

        assertEquals(1, firstMove.ply());
        assertEquals("WHITE", firstMove.color());
        assertEquals("Player1", firstMove.playerName());
        assertEquals(1500, firstMove.playerRating());
        assertEquals("e2e4", firstMove.uci());
        assertEquals("e4", firstMove.san());

        PlayedMove secondMove = moves.get(1);

        assertEquals("BLACK", secondMove.color());
        assertEquals(1650, secondMove.playerRating());

        PlayedMove thirdMove = moves.get(2);

        assertEquals(2, thirdMove.moveNumber());
        assertEquals("Nf3", thirdMove.san());

        // Verify continuity between consecutive positions.
        assertEquals(
                firstMove.afterFen(),
                secondMove.beforeFen()
        );
    }

    @Test
    void rejectsPawnPushesThatAreNotLegalForTheSideToMove() {
        for (String pgn : List.of(
                "[Event \"X\"]\n\n1. e5 *",
                "[Event \"X\"]\n\n1. e4 e4 *",
                "[Event \"X\"]\n\n1... e5 *",
                "[Event \"X\"]\n\n1... e4 *")) {
            assertThrows(
                    InvalidPgnException.class,
                    () -> service.getPlayedMoves(pgn),
                    pgn
            );
        }
    }

    @Test
    void keepsLegalPawnPushesCapturesAndEnPassant() throws Exception {
        List<PlayedMove> moves = service.getPlayedMoves(
                "[Event \"X\"]\n\n1. e4 a6 2. e5 d5 3. exd6 *");

        assertEquals(5, moves.size());
        assertEquals("e5d6", moves.getLast().uci());
    }
}
