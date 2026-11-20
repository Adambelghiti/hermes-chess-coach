package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StockfishBoundedExecutionTest {
    private static final String FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static final String OUTPUT = "uciok\nreadyok\ninfo depth 12 multipv 1 score cp 20 pv e2e4\nbestmove e2e4\n";

    @Test
    void synchronousDeadlineKillsAndReapsRealNativeProcess() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Process> child = new java.util.concurrent.atomic.AtomicReference<>();
        StockfishService engine = new StockfishService("unused", 10000) {
            @Override protected Process startEngine() throws IOException {
                Process process = new ProcessBuilder(System.getProperty("java.home") + "/bin/java",
                        "-cp", System.getProperty("java.class.path"), HangingEngine.class.getName()).start();
                child.set(process);
                entered.countDown();
                return process;
            }
        };
        GameReviewService review = mock(GameReviewService.class);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            engine.evaluate(FEN, 12);
            return new GameAnalysisResponse(0, List.of(), List.of());
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 1, 1, 1000, 10, 10000)) {
            var response = jobs.analyze(new GameReviewRequest("*", null));
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            CountDownLatch completed = new CountDownLatch(1);
            response.setResultHandler(value -> completed.countDown());
            assertTrue(completed.await(3, TimeUnit.SECONDS));
            assertEquals("JOB_TIMEOUT", assertInstanceOf(ReviewJobException.class, response.getResult()).error().code());
            assertTrue(child.get().waitFor(3, TimeUnit.SECONDS));
            assertFalse(child.get().isAlive());
        } finally {
            if (child.get() != null) child.get().destroyForcibly();
        }
    }

    public static class HangingEngine {
        public static void main(String[] arguments) throws Exception {
            System.out.print("uciok\nreadyok\n");
            System.out.flush();
            Thread.sleep(60000);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void synchronousDeadlineBoundsCacheLockOrEnginePermitWaitWithoutKillingAsyncOwner(boolean sharedKey) throws Exception {
        CountDownLatch entered = new CountDownLatch(1), gate = new CountDownLatch(1);
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = new StockfishService("unused", 5000, 1, 256, 300000) {
            @Override protected Process startEngine() throws IOException {
                starts.incrementAndGet();
                entered.countDown();
                try { return process(OUTPUT, gate, new CountDownLatch(0)); }
                catch (Exception error) { throw new IOException(error); }
            }
        };
        GameReviewService review = mock(GameReviewService.class);
        CountDownLatch waiterEntered = new CountDownLatch(1);
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(call -> {
            boolean waiter = call.getArgument(0).equals("waiter");
            if (waiter) waiterEntered.countDown();
            engine.evaluate(FEN, waiter && !sharedKey ? 13 : 12);
            return new GameAnalysisResponse(0, List.of(), List.of());
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 2, 2, 5000, 10, 10000)) {
            String owner = jobs.submit(new GameReviewRequest("owner", 12)).id();
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            var waiter = jobs.analyze(new GameReviewRequest("waiter", 12),
                    System.nanoTime() - TimeUnit.MILLISECONDS.toNanos(4500));
            assertTrue(waiterEntered.await(2, TimeUnit.SECONDS));
            CountDownLatch complete = new CountDownLatch(1);
            waiter.setResultHandler(value -> complete.countDown());
            assertTrue(complete.await(2, TimeUnit.SECONDS));
            assertEquals("JOB_TIMEOUT", assertInstanceOf(ReviewJobException.class, waiter.getResult()).error().code());
            assertEquals(1, gate.getCount(), "Waiter timeout must not kill owner's native process");
            gate.countDown();
            ReviewJobServiceTest.await(() -> jobs.status(owner).state() == ReviewJobState.SUCCEEDED);
            assertEquals(1, starts.get());
        } finally { gate.countDown(); }
    }

    @Test
    void shouldCoalesceConcurrentIdenticalEvaluationsAndSeparateDepthAndModes() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = engine(starts, 256, 300000, new CountDownLatch(0), new CountDownLatch(0));
        try (ExecutorService callers = Executors.newFixedThreadPool(8)) {
            List<Callable<StockfishEvaluationResponse>> calls = java.util.stream.IntStream.range(0, 12)
                    .mapToObj(i -> (Callable<StockfishEvaluationResponse>) () -> engine.evaluate(FEN, 12)).toList();
            for (Future<StockfishEvaluationResponse> result : callers.invokeAll(calls)) {
                assertEquals(20, result.get().centipawns());
            }
        }
        assertEquals(1, starts.get());
        engine.evaluate(FEN, 13);
        engine.evaluateMultiPv(FEN, 12, 3);
        engine.evaluateMultiPv(FEN, 12, 3);
        engine.evaluateMultiPv(FEN, 12, 2);
        assertEquals(5, starts.get(), "Incomplete MultiPV results must not be cached");
    }

    @Test
    void shouldEvictBoundedCacheAndExpireEntries() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = engine(starts, 1, 50, new CountDownLatch(0), new CountDownLatch(0));
        engine.evaluate(FEN, 12);
        engine.evaluate(FEN, 11); // Both results reach their requested depth and are cacheable.
        engine.evaluate(FEN, 12);
        assertEquals(3, starts.get());
        TimeUnit.MILLISECONDS.sleep(80);
        engine.evaluate(FEN, 12);
        assertEquals(4, starts.get());
    }

    @Test
    void shouldNeverCacheFailuresOrMissingScores() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = new StockfishService("unused", 1000, 2, 256, 300000) {
            @Override
            protected Process startEngine() throws IOException {
                if (starts.incrementAndGet() == 1) throw new IOException("unavailable");
                try { return process("uciok\nreadyok\nbestmove e2e4\n", new CountDownLatch(0), new CountDownLatch(0)); }
                catch (Exception exception) { throw new IOException(exception); }
            }
        };
        assertThrows(IOException.class, () -> engine.evaluate(FEN, 12));
        assertNull(engine.evaluate(FEN, 12).centipawns());
        assertNull(engine.evaluate(FEN, 12).centipawns());
        assertEquals(3, starts.get());
    }

    @Test
    void shouldNotCacheScoresFromAnIncompleteSearchDepth() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = engine(starts, 256, 300000, new CountDownLatch(0), new CountDownLatch(0));
        engine.evaluate(FEN, 14); // Controlled engine only reached depth 12.
        engine.evaluate(FEN, 14);
        assertEquals(2, starts.get());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKillNativeProcessOnJobCancellationOrDeadline(boolean deadline) throws Exception {
        assertNativeCleanup(deadline, false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKillTargetedSearchOnJobCancellationOrDeadline(boolean deadline) throws Exception {
        assertNativeCleanup(deadline, true);
    }

    private void assertNativeCleanup(boolean deadline, boolean targeted) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch killed = new CountDownLatch(1);
        CountDownLatch blocked = new CountDownLatch(1);
        Process process = process(OUTPUT, blocked, killed);
        StockfishService engine = new StockfishService("unused", 10000) {
            @Override
            protected Process startEngine() { entered.countDown(); return process; }
        };
        GameReviewService review = mock(GameReviewService.class);
        when(review.analyzeGame("*", 12)).thenAnswer(invocation -> {
            if (targeted) engine.evaluateRootMoves(FEN, 12, List.of("e2e4", "d2d4"));
            else engine.evaluateMultiPv(FEN, 12, 3);
            return new GameAnalysisResponse(0, List.of(), List.of());
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 1, 1, deadline ? 300 : 5000, 10, 10000)) {
            String id = jobs.submit(new GameReviewRequest("*", 12)).id();
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            if (!deadline) jobs.cancel(id);
            assertTrue(killed.await(3, TimeUnit.SECONDS));
            assertEquals(deadline ? ReviewJobState.TIMED_OUT : ReviewJobState.CANCELLED, jobs.status(id).state());
            verify(process, atLeastOnce()).destroyForcibly();
        } finally { blocked.countDown(); }
    }

    @Test
    void shouldRejectProcessRegistrationAfterCancellationAndNotLeakThreadLocal() throws Exception {
        ReviewExecution context = new ReviewExecution();
        Process process = mock(Process.class);
        try (ReviewExecution ignored = context.attach()) {
            context.cancel();
            assertThrows(InterruptedException.class, () -> ReviewExecution.register(process));
            verify(process).destroyForcibly();
        }
        assertDoesNotThrow(ReviewExecution::checkpoint);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldIsolateCancellationOfOwnerAndWaiterForSharedEvaluation(boolean cancelOwner) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = engine(starts, 256, 300000, gate, entered);
        GameReviewService review = mock(GameReviewService.class);
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(invocation -> {
            engine.evaluate(FEN, 12);
            return new GameAnalysisResponse(0, List.of(), List.of());
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 2, 2, 5000, 10, 10000)) {
            String owner = jobs.submit(new GameReviewRequest("owner", 12)).id();
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            String waiter = jobs.submit(new GameReviewRequest("waiter", 12)).id();
            ReviewJobServiceTest.await(() -> jobs.status(waiter).state() == ReviewJobState.RUNNING);
            jobs.cancel(cancelOwner ? owner : waiter);
            if (!cancelOwner) {
                assertEquals(1, gate.getCount(), "Cancelling a waiter must not kill the owner's process");
                gate.countDown();
            }
            String survivor = cancelOwner ? waiter : owner;
            ReviewJobServiceTest.await(() -> jobs.status(survivor).state() == ReviewJobState.SUCCEEDED);
            assertEquals(cancelOwner ? 2 : 1, starts.get());
        } finally { gate.countDown(); }
    }

    @Test
    void shouldReapKilledProcessEvenWhenWorkerWasInterruptedDuringCleanup() throws Exception {
        Process process = process(OUTPUT, new CountDownLatch(0), new CountDownLatch(0));
        when(process.waitFor(2, TimeUnit.SECONDS))
                .thenThrow(new InterruptedException("cancel during cleanup")).thenReturn(true);
        StockfishService engine = new StockfishService("unused", 1000) {
            @Override protected Process startEngine() { return process; }
        };
        try {
            assertThrows(InterruptedException.class, () -> engine.evaluate(FEN, 12));
            verify(process).destroyForcibly();
            verify(process, times(2)).waitFor(2, TimeUnit.SECONDS);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    @Test
    void shouldLimitActualProcessesAcrossConcurrentDifferentRequests() throws Exception {
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger starts = new AtomicInteger();
        StockfishService engine = engine(starts, 256, 300000, gate, entered);
        try (ExecutorService callers = Executors.newFixedThreadPool(5)) {
            List<Future<?>> requests = new java.util.ArrayList<>();
            for (int depth = 8; depth < 13; depth++) {
                int requested = depth;
                requests.add(callers.submit(() -> engine.evaluate(FEN, requested)));
            }
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertEquals(2, starts.get());
            gate.countDown();
            for (Future<?> request : requests) request.get(3, TimeUnit.SECONDS);
            assertEquals(5, starts.get());
        } finally { gate.countDown(); }
    }

    private StockfishService engine(AtomicInteger starts, int cacheSize, long ttl,
                                   CountDownLatch gate, CountDownLatch entered) {
        return new StockfishService("unused", 5000, 2, cacheSize, ttl) {
            @Override
            protected Process startEngine() throws IOException {
                starts.incrementAndGet();
                entered.countDown();
                try { return process(OUTPUT, gate, new CountDownLatch(0)); }
                catch (Exception exception) { throw new IOException(exception); }
            }
        };
    }

    private Process process(String output, CountDownLatch gate, CountDownLatch killed) throws Exception {
        Process process = mock(Process.class);
        InputStream stream = new FilterInputStream(new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8))) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                // Simulate a native pipe that is not unblocked by a thread interrupt.
                while (gate.getCount() != 0) {
                    try { gate.await(); } catch (InterruptedException ignored) { }
                }
                return super.read(b, off, len);
            }
        };
        when(process.getInputStream()).thenReturn(stream);
        when(process.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(process.waitFor(2, TimeUnit.SECONDS)).thenReturn(true);
        when(process.destroyForcibly()).thenAnswer(invocation -> {
            gate.countDown(); killed.countDown(); return process;
        });
        return process;
    }
}
