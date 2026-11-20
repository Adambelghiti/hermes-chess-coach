package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StockfishParsingTest {
    private static final String FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private final AtomicInteger starts = new AtomicInteger();

    @ParameterizedTest
    @ValueSource(strings = {"cp 300", "mate -3"})
    void shouldKeepScoreDepthWhenLaterInfoContainsOnlyDepth(String score) throws Exception {
        StockfishService engine = engine("info depth 8 score " + score + "\n"
                + "info depth 12 currmove e2e4 currmovenumber 1\n");

        StockfishEvaluationResponse result = engine.evaluate(FEN, 12);
        assertEquals(8, result.depth());
        assertEquals("e2e4", result.bestMove());
        assertEquals(score.startsWith("cp") ? Integer.valueOf(300) : null, result.centipawns());
        assertEquals(score.startsWith("mate") ? Integer.valueOf(-3) : null, result.mateIn());
        engine.evaluate(FEN, 12);
        assertEquals(2, starts.get(), "Depth-only info must not make a shallow score cacheable");
    }

    @Test
    void shouldNotReportSearchDepthWithoutAnyScore() throws Exception {
        StockfishService engine = engine("info depth 12 currmove e2e4 currmovenumber 1\n");
        StockfishEvaluationResponse result = engine.evaluate(FEN, 12);
        assertNull(result.centipawns());
        assertNull(result.mateIn());
        assertEquals(0, result.depth());
        engine.evaluate(FEN, 12);
        assertEquals(2, starts.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cp 300", "mate 3"})
    void shouldReplaceScoreAndDepthTogetherAndClearPreviousScoreType(String firstScore) throws Exception {
        boolean wasMate = firstScore.startsWith("mate");
        StockfishService engine = engine("info depth 8 score " + firstScore + "\n"
                + "info depth 12 score " + (wasMate ? "cp 20" : "mate -2") + "\n"
                + "info depth 16 currmove e2e4 currmovenumber 1\n");

        StockfishEvaluationResponse result = engine.evaluate(FEN, 12);
        assertEquals(12, result.depth());
        assertEquals(wasMate ? Integer.valueOf(20) : null, result.centipawns());
        assertEquals(wasMate ? null : Integer.valueOf(-2), result.mateIn());
        assertEquals(result, engine.evaluate(FEN, 12));
        assertEquals(1, starts.get(), "A genuine exact score at the requested depth remains cacheable");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cp 300 lowerbound", "cp -300 upperbound", "mate 3 lowerbound", "mate -3 upperbound"})
    void shouldNeverReturnOrCacheBoundOnlyScoresAsExact(String boundScore) throws Exception {
        StockfishService engine = engine("info depth 12 score " + boundScore + "\n");
        StockfishEvaluationResponse result = engine.evaluate(FEN, 12);
        assertNull(result.centipawns());
        assertNull(result.mateIn());
        assertEquals(0, result.depth());
        engine.evaluate(FEN, 12);
        assertEquals(2, starts.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"lowerbound", "upperbound"})
    void shouldKeepEarlierExactScoreAndItsDepthWhenLaterScoreIsBounded(String bound) throws Exception {
        StockfishService engine = engine("info depth 8 score cp 25\ninfo depth 12 score cp 900 " + bound + "\n");
        StockfishEvaluationResponse result = engine.evaluate(FEN, 12);
        assertEquals(25, result.centipawns());
        assertNull(result.mateIn());
        assertEquals(8, result.depth());
        engine.evaluate(FEN, 12);
        assertEquals(2, starts.get());
    }

    @Test
    void shouldCacheLaterExactScoreAfterBoundedSearchInformation() throws Exception {
        StockfishService engine = engine("info depth 12 score cp 900 lowerbound\ninfo depth 12 score cp 17\n");
        StockfishEvaluationResponse result = engine.evaluate(FEN, 12);
        assertEquals(17, result.centipawns());
        assertEquals(12, result.depth());
        assertEquals(result, engine.evaluate(FEN, 12));
        assertEquals(1, starts.get());
    }

    @Test
    void shouldPreserveTerminalMateZeroEvaluation() throws Exception {
        StockfishEvaluationResponse result = engine("info depth 0 score mate 0\n").evaluate(FEN, 12);
        assertNull(result.centipawns());
        assertEquals(0, result.mateIn());
        assertEquals(0, result.depth());
    }

    private StockfishService engine(String information) {
        return new StockfishService("unused", 5000) {
            @Override
            protected Process startEngine() throws IOException {
                starts.incrementAndGet();
                Process process = mock(Process.class);
                String transcript = "uciok\nreadyok\n" + information + "bestmove e2e4\n";
                when(process.getInputStream()).thenReturn(
                        new ByteArrayInputStream(transcript.getBytes(StandardCharsets.UTF_8)));
                when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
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
