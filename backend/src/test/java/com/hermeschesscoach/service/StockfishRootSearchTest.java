package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StockfishRootSearchTest {
    private static final String FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static final String FIRST = "info depth 12 multipv 1 score cp 20 pv e2e4\n";
    private static final String SECOND = "info depth 12 multipv 2 score cp 10 pv d2d4\n";
    private static final String THIRD = "info depth 12 multipv 3 score cp 0 pv g1f3\n";
    private final AtomicInteger starts = new AtomicInteger();
    private final List<ByteArrayOutputStream> commands = new ArrayList<>();

    @ParameterizedTest
    @ValueSource(strings = {
            "info depth 12 multipv 3 score cp 0 lowerbound pv g1f3\n",
            "info depth 12 multipv 3 score cp 0 upperbound pv g1f3\n",
            "info depth 11 multipv 3 score cp 0 pv g1f3\n",
            "info depth 12 multipv 3 score cp 0 pv d2d4\n",
            "info depth 12 multipv 3 score cp 0 pv a1a8\n",
            "info depth 12 multipv 3 score cp 0\n",
            "info depth 12 multipv 3 score cp 30 pv g1f3\n",
            "info depth 12 multipv 3 score cp 0 score mate 2 pv g1f3\n",
            ""
    })
    void invalidOrIncompleteFramesAreNeitherDefinitiveNorCached(String third) throws Exception {
        StockfishService engine = engine(FIRST + SECOND + third);
        assertTrue(engine.evaluateMultiPv(FEN, 12, 3).lines().isEmpty());
        assertTrue(engine.evaluateMultiPv(FEN, 12, 3).lines().isEmpty());
        assertEquals(2, starts.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"lowerbound", "upperbound"})
    void laterBoundInvalidatesEarlierExactRankAtSameDepth(String bound) throws Exception {
        StockfishService engine = engine(FIRST + SECOND + THIRD
                + "info depth 12 multipv 1 score cp 300 " + bound + " pv e2e4\n");
        assertTrue(engine.evaluateMultiPv(FEN, 12, 3).lines().isEmpty());
        engine.evaluateMultiPv(FEN, 12, 3);
        assertEquals(2, starts.get());
    }

    @Test
    void laterUnscoredPvInvalidatesPreviouslyExactRank() throws Exception {
        StockfishService engine = engine(FIRST + SECOND + THIRD + "info depth 12 multipv 1 pv e2e4\n");
        assertTrue(engine.evaluateMultiPv(FEN, 12, 3).lines().isEmpty());
    }

    @Test
    void completeFramesCacheAndRestrictedKeysIncludeCanonicalRootSetAndDepth() throws Exception {
        StockfishService engine = engine(FIRST + SECOND);
        var first = engine.evaluateRootMoves(FEN, 12, List.of("e2e4", "d2d4"));
        assertEquals(2, first.lines().size());
        assertEquals(first, engine.evaluateRootMoves(FEN, 12, List.of("d2d4", "e2e4")));
        assertEquals(1, starts.get());
        assertTrue(commands.getFirst().toString(StandardCharsets.UTF_8)
                .contains("go depth 12 searchmoves d2d4 e2e4"));
        assertEquals(first, engine.evaluateMultiPv(FEN, 12, 2));
        assertEquals(2, starts.get(), "Unrestricted and restricted modes must not share keys");
        assertTrue(engine.evaluateRootMoves(FEN, 12, List.of("e2e4", "g1f3")).lines().isEmpty());
        assertTrue(engine.evaluateRootMoves(FEN, 13, List.of("e2e4", "d2d4")).lines().isEmpty());
        assertEquals(4, starts.get());
    }

    @Test
    void supportsFiveBoundedRootsForPlayedAndIndependentBest() throws Exception {
        StockfishService engine = engine(FIRST + SECOND + THIRD
                + "info depth 12 multipv 4 score cp -10 pv b1c3\n"
                + "info depth 12 multipv 5 score cp -20 pv c2c4\n");
        var roots = List.of("e2e4", "d2d4", "g1f3", "b1c3", "c2c4");
        assertEquals(5, engine.evaluateRootMoves(FEN, 12, roots).lines().size());
        assertEquals(5, engine.evaluateRootMoves(FEN, 12, roots).lines().size());
        assertEquals(1, starts.get());
        assertThrows(IllegalArgumentException.class, () -> engine.evaluateRootMoves(FEN, 12,
                List.of("e2e4", "d2d4", "g1f3", "b1c3", "c2c4", "g2g3")));
        assertEquals(1, starts.get());
    }

    @Test
    void rejectsIllegalDuplicateOrInjectedSearchMovesBeforeStartingProcess() {
        StockfishService engine = engine(FIRST + SECOND);
        for (var roots : List.of(List.of("e2e4", "a1a8"), List.of("e2e4", "e2e4"),
                List.of("e2e4", "d2d4\nquit"), List.of("e2e4"))) {
            assertThrows(IllegalArgumentException.class, () -> engine.evaluateRootMoves(FEN, 12, roots));
        }
        assertEquals(0, starts.get());
    }

    @Test
    void cancellationStopsTargetedSearchEvenBeforeCacheLookup() throws Exception {
        StockfishService engine = engine(FIRST + SECOND);
        engine.evaluateRootMoves(FEN, 12, List.of("e2e4", "d2d4"));
        ReviewExecution execution = new ReviewExecution();
        try (ReviewExecution ignored = execution.attach()) {
            execution.cancel();
            assertThrows(InterruptedException.class, () -> engine.evaluateRootMoves(FEN, 12, List.of("e2e4", "d2d4")));
        }
        assertEquals(1, starts.get());
    }

    private StockfishService engine(String information) {
        return new StockfishService("unused", 5000) {
            @Override protected Process startEngine() throws IOException {
                starts.incrementAndGet();
                Process process = mock(Process.class);
                String transcript = "uciok\nreadyok\n" + information + "bestmove e2e4\n";
                when(process.getInputStream()).thenReturn(new ByteArrayInputStream(transcript.getBytes(StandardCharsets.UTF_8)));
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                commands.add(output);
                when(process.getOutputStream()).thenReturn(output);
                try {
                    when(process.waitFor(2, TimeUnit.SECONDS)).thenReturn(true);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IOException(exception);
                }
                return process;
            }
        };
    }
}
