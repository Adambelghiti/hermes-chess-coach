package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EngineResourceSafetyTest {
    @Test void readinessHandshakeUsesNormalProcessLifecycleWithoutSearching() throws Exception {
        Process process = mock(Process.class);
        var commands = new ByteArrayOutputStream();
        when(process.getInputStream()).thenReturn(new ByteArrayInputStream("uciok\nreadyok\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        when(process.getOutputStream()).thenReturn(commands);
        when(process.waitFor(2, TimeUnit.SECONDS)).thenReturn(true);
        var registry = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        StockfishService engine = new StockfishService("unused", 1000, 1, 0, 1000) {
            @Override protected Process startEngine() { return process; }
        };
        engine.observe(registry);
        assertTrue(engine.checkReady(1000));
        String sent = commands.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(sent.lines().toList().containsAll(java.util.List.of("uci", "isready", "quit")));
        assertFalse(sent.contains("go ")); assertFalse(sent.contains("position "));
        assertEquals(0.0, registry.get("hermes.engine.slots.busy").gauge().value());
        assertEquals(1.0, registry.get("hermes.engine.process.starts").counter().count());
        assertEquals(1, registry.get("hermes.engine.duration").tag("mode", "probe").timer().count());
    }

    @Test void unreapedNativeProcessCannotReleaseCapacityForAnotherProcess() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        Process process = mock(Process.class);
        when(process.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(
                "uciok\nreadyok\ninfo depth 12 score cp 20\nbestmove e2e4\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(process.waitFor(2, TimeUnit.SECONDS)).thenReturn(false);
        when(process.isAlive()).thenReturn(true);
        when(process.destroyForcibly()).thenReturn(process);
        StockfishService engine = new StockfishService("unused", 500, 1, 0, 1000) {
            @Override protected Process startEngine() { starts.incrementAndGet(); return process; }
        };
        String fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
        engine.evaluate(fen, 12);
        assertThrows(EngineTimeoutException.class, () -> engine.evaluate(fen, 12));
        assertEquals(1, starts.get(), "An OS process that did not exit still consumes its slot");
    }

    @Test void cancelledStaticExchangeStopsInsteadOfDoingMoreCpuWork() {
        ReviewExecution execution = new ReviewExecution();
        try (ReviewExecution ignored = execution.attach()) {
            execution.cancel();
            var see = new StaticExchangeService(new MaterialEvaluationService());
            assertThrows(InterruptedException.class, () -> see.evaluateExchange(
                    "4k3/8/3p4/4q3/3P4/8/8/4K3 w - - 0 1", com.github.bhlangonijr.chesslib.Square.E5));
        }
    }
}
