package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.junit.jupiter.api.Test;

import com.hermeschesscoach.dto.MultiPvResponse;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;

class StockfishServiceTest {

    /** Same resolution as the application, with a clear failure when explicitly misconfigured. */
    private static String enginePath() {
        String configured = System.getenv("STOCKFISH_PATH");
        if (configured != null && !configured.isBlank()) {
            assertTrue(Files.isRegularFile(Path.of(configured)),
                    "STOCKFISH_PATH does not point to a Stockfish binary: " + configured);
            return configured;
        }
        String local = "D:/tools/stockfish/stockfish.exe";
        if (Files.isRegularFile(Path.of(local))) return local;
        String executable = System.getProperty("os.name", "")
                .toLowerCase(java.util.Locale.ROOT).contains("win")
                ? "stockfish.exe" : "stockfish";
        String path = System.getenv("PATH");
        if (path != null) {
            for (String directory : path.split(File.pathSeparator)) {
                Path candidate = Path.of(directory, executable);
                if (Files.isRegularFile(candidate)) return candidate.toString();
            }
        }
        if (System.getenv("CI") != null) {
            fail("CI must provide a Stockfish binary via STOCKFISH_PATH");
        }
        assumeTrue(false, "Install Stockfish or set STOCKFISH_PATH to run real-engine tests");
        return null;
    }

    @Test
    void shouldReturnBestMove() throws Exception {

        String path = enginePath();

        StockfishService service = new StockfishService(path);

        String fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

        String bestMove = service.getBestMove(fen, 10);

        System.out.println("Best move: " + bestMove);

        assertTrue(bestMove.matches("[a-h][1-8][a-h][1-8][qrbn]?"));
    }

    @Test
    void shouldEvaluatePosition() throws Exception {

        String path = enginePath();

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

    @Test
    void shouldReturnMultipleVariations() throws Exception {

        String path = enginePath();

        StockfishService service = new StockfishService(path);

        String fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

        MultiPvResponse result =
                service.evaluateMultiPv(fen, 10, 3);

        System.out.println(result);

        assertEquals(3, result.lines().size());

        assertEquals(1, result.lines().get(0).rank());
        assertEquals(2, result.lines().get(1).rank());
        assertEquals(3, result.lines().get(2).rank());

        assertEquals(
                result.bestMove(),
                result.lines().getFirst().moves().getFirst()
        );

        for (var line : result.lines()) {

            assertFalse(line.moves().isEmpty());

            assertEquals(10, line.depth());

            assertTrue(line.centipawns() != null
                    || line.mateIn() != null);
        }
    }
}