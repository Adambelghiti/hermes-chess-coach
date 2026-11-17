package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StockfishServiceTest {

    @Test
    void shouldReturnBestMove() throws Exception {

        String path = System.getenv().getOrDefault(
                "STOCKFISH_PATH",
                "D:/tools/stockfish/stockfish.exe"
        );

        assumeTrue(Files.isRegularFile(Path.of(path)));

        StockfishService service = new StockfishService(path);

        String fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

        String bestMove = service.getBestMove(fen, 10);

        System.out.println("Best move: " + bestMove);

        assertTrue(bestMove.matches("[a-h][1-8][a-h][1-8][qrbn]?"));
    }

    @Test
    void shouldEvaluatePosition() throws Exception {

        String path = System.getenv().getOrDefault(
                "STOCKFISH_PATH",
                "D:/tools/stockfish/stockfish.exe"
        );

        assumeTrue(Files.isRegularFile(Path.of(path)));

        StockfishService service = new StockfishService(path);

        String fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

        StockfishEvaluationResponse result =
                service.evaluate(fen, 10);

        System.out.println(result);

        assertEquals(10, result.depth());

        assertTrue(result.centipawns() != null);

        assertTrue(result.bestMove()
                .matches("[a-h][1-8][a-h][1-8][qrbn]?"));
    }

    @Test
    void shouldRejectInvalidDepth() {

        StockfishService service =
                new StockfishService("unused");

        assertThrows(
                IllegalArgumentException.class,
                () -> service.evaluate("unused", 21)
    );
    }

    @Test
    void shouldRejectInvalidFen() {

        StockfishService service =
                new StockfishService("unused");

        assertThrows(
                IllegalArgumentException.class,
                () -> service.evaluate("invalid-fen", 10)
    );
    }
}