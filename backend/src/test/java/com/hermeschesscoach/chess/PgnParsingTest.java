package com.hermeschesscoach.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.game.Game;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.pgn.GameLoader;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PgnParsingTest {

    @Test
    void shouldParseChessGame() throws Exception {

        String pgn = """
            [Event "Chess.com"]
            [White "adam3zwa"]
            [Black "Opponent"]
            [Result "1-0"]

            1. e4 {[%clk 0:05:00]} e5
            2. Nf3 Nc6
            3. Bc4 Bc5 1-0
            """;

        // TODO 1 : Charger la partie avec GameLoader
        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        // TODO 2 : Charger les coups
        game.loadMoveText();

        // TODO 3 : Vérifier le joueur blanc
        assertEquals("adam3zwa", game.getWhitePlayer().getName());

        // TODO 4 : Vérifier le nombre de demi-coups
        assertEquals(6, game.getHalfMoves().size());

        // TODO 5 : Créer un échiquier
        Board board = new Board();

        // TODO 6 : Rejouer tous les coups
        for (Move move : game.getHalfMoves()) {
            board.doMove(move);
        }

        // TODO 7 : Vérifier la position finale
        assertEquals(
                "r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4",
            board.getFen()
        );
    }
}