package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewJobServiceTest {
    private final GameReviewService review = mock(GameReviewService.class);
    private final GameAnalysisResponse result = new GameAnalysisResponse(0, List.of(), List.of(),
            new GameStatisticsService().summarize(List.of()));

    @Test
    void synchronousDeadlineIncludesTimeBeforeAdmission() {
        try (ReviewJobService jobs = jobs(1, 1, 100, 10, 10000)) {
            var response = jobs.analyze(new GameReviewRequest("*", null),
                    System.nanoTime() - TimeUnit.SECONDS.toNanos(1));
            assertTrue(response.hasResult());
            ReviewJobException failure = assertInstanceOf(ReviewJobException.class, response.getResult());
            assertEquals("JOB_TIMEOUT", failure.error().code());
            verifyNoInteractions(review);
        }
    }

    @Test
    void mvcCompletionNeverRunsUnderLifecycleMonitor() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result;
        });
        try (ReviewJobService jobs = jobs(1, 1, 5000, 10, 10000)) {
            var response = jobs.analyze(new GameReviewRequest("*", null));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            CompletableFuture<Boolean> held = new CompletableFuture<>();
            response.setResultHandler(value -> held.complete(Thread.holdsLock(jobs)));
            release.countDown();
            assertFalse(held.get(2, TimeUnit.SECONDS));
        } finally { release.countDown(); }
    }

    @Test
    void shouldCompleteAndRetainOriginalResultAndTerminalState() throws Exception {
        when(review.analyzeGame("*", 12)).thenReturn(result);
        try (ReviewJobService jobs = jobs(1, 1, 5000, 10, 10000)) {
            ReviewJobResponse submitted = jobs.submit(new GameReviewRequest("*", null));
            await(() -> jobs.status(submitted.id()).state() == ReviewJobState.SUCCEEDED);
            assertSame(result, jobs.result(submitted.id()));
            assertEquals(ReviewJobState.SUCCEEDED, jobs.cancel(submitted.id()).state());
            assertNotNull(jobs.status(submitted.id()).finishedAt());
            verify(review).analyzeGame("*", 12);
        }
    }

    @Test
    void shouldBoundConcurrentSubmissionsAndRejectExcessWithoutCallerRuns() throws Exception {
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(invocation -> {
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            entered.countDown();
            try { release.await(); return result; } finally { active.decrementAndGet(); }
        });
        try (ReviewJobService jobs = jobs(2, 2, 5000, 100, 10000);
             ExecutorService callers = Executors.newFixedThreadPool(8)) {
            List<Future<String>> requests = new ArrayList<>();
            CountDownLatch start = new CountDownLatch(1);
            for (int i = 0; i < 12; i++) {
                requests.add(callers.submit(() -> {
                    start.await();
                    try { return jobs.submit(new GameReviewRequest("*", 12)).id(); }
                    catch (ReviewJobException exception) {
                        assertEquals(503, exception.error().status());
                        assertEquals("REVIEW_QUEUE_FULL", exception.error().code());
                        return null;
                    }
                }));
            }
            start.countDown();
            int accepted = 0;
            for (Future<String> request : requests) {
                if (request.get(3, TimeUnit.SECONDS) != null) accepted++;
            }
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertEquals(4, accepted);
            assertEquals(2, peak.get());
            release.countDown();
        }
    }

    @Test
    void shouldRemoveCancelledQueuedWorkAndAllowReplacement() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(review.analyzeGame("running", 12)).thenAnswer(invocation -> {
            entered.countDown(); release.await(); return result;
        });
        try (ReviewJobService jobs = jobs(1, 1, 5000, 10, 10000)) {
            jobs.submit(new GameReviewRequest("running", 12));
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            String queued = jobs.submit(new GameReviewRequest("queued", 12)).id();
            assertEquals(ReviewJobState.QUEUED, jobs.status(queued).state());
            assertEquals("JOB_NOT_READY", assertThrows(ReviewJobException.class,
                    () -> jobs.result(queued)).error().code());
            assertEquals(ReviewJobState.CANCELLED, jobs.cancel(queued).state());
            jobs.submit(new GameReviewRequest("replacement", 12));
            verify(review, never()).analyzeGame("queued", 12);
            release.countDown();
        }
    }

    @Test
    void shouldInterruptRunningJobAndIgnoreLateSuccessfulCompletion() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(invocation -> {
            entered.countDown();
            try { new CountDownLatch(1).await(); }
            catch (InterruptedException exception) { interrupted.countDown(); }
            return result; // Simulate a dependency returning despite cancellation.
        });
        try (ReviewJobService jobs = jobs(1, 1, 5000, 10, 10000)) {
            String id = jobs.submit(new GameReviewRequest("*", 12)).id();
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertEquals(ReviewJobState.CANCELLED, jobs.cancel(id).state());
            assertTrue(interrupted.await(3, TimeUnit.SECONDS));
            assertEquals("JOB_CANCELLED", assertThrows(ReviewJobException.class,
                    () -> jobs.result(id)).error().code());
        }
    }

    @Test
    void shouldDeadlineRunningAndQueuedJobsIncludingQueueWait() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        CountDownLatch exit = new CountDownLatch(1);
        when(review.analyzeGame("running", 12)).thenAnswer(invocation -> {
            entered.countDown();
            try { exit.await(); }
            catch (InterruptedException exception) { interrupted.countDown(); exit.await(); }
            return result;
        });
        try (ReviewJobService jobs = jobs(1, 1, 300, 10, 10000)) {
            String running = jobs.submit(new GameReviewRequest("running", 12)).id();
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            String queued = jobs.submit(new GameReviewRequest("queued", 12)).id();
            assertTrue(interrupted.await(3, TimeUnit.SECONDS));
            await(() -> jobs.status(queued).state() == ReviewJobState.TIMED_OUT);
            assertEquals(ReviewJobState.TIMED_OUT, jobs.status(running).state());
            assertEquals(504, assertThrows(ReviewJobException.class, () -> jobs.result(queued)).error().status());
            verify(review, never()).analyzeGame("queued", 12);
        } finally { exit.countDown(); }
    }

    @Test
    void shouldSanitizeFailuresAndNotCacheFailedJobs() throws Exception {
        when(review.analyzeGame("*", 12)).thenThrow(new IOException("D:/private/engine.exe"));
        try (ReviewJobService jobs = jobs(1, 1, 5000, 10, 10000)) {
            String id = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(id).state() == ReviewJobState.FAILED);
            assertEquals("ENGINE_UNAVAILABLE", jobs.status(id).error().code());
            assertFalse(jobs.status(id).error().message().contains("private"));
            assertEquals(503, assertThrows(ReviewJobException.class, () -> jobs.result(id)).error().status());
        }
    }

    @Test
    void shouldBoundRetentionAndExpireTerminalJobs() throws Exception {
        when(review.analyzeGame("*", 12)).thenReturn(result);
        try (ReviewJobService jobs = jobs(1, 1, 5000, 1, 1000)) {
            String id = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(id).state() == ReviewJobState.SUCCEEDED);
            assertEquals("REVIEW_JOB_CAPACITY", assertThrows(ReviewJobException.class,
                    () -> jobs.submit(new GameReviewRequest("*", 12))).error().code());
            await(() -> {
                try { jobs.status(id); return false; }
                catch (ReviewJobException exception) { return exception.error().status() == 404; }
            });
            jobs.submit(new GameReviewRequest("*", 12));
        }
    }

    @Test
    void shouldCancelOutstandingJobsOnShutdownAndRejectNewWork() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(invocation -> {
            entered.countDown(); new CountDownLatch(1).await(); return result;
        });
        ReviewJobService jobs = jobs(1, 1, 5000, 10, 10000);
        String id = jobs.submit(new GameReviewRequest("*", 12)).id();
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        jobs.close();
        assertEquals(ReviewJobState.CANCELLED, jobs.status(id).state());
        assertEquals(503, assertThrows(ReviewJobException.class,
                () -> jobs.submit(new GameReviewRequest("*", 12))).error().status());
    }

    private ReviewJobService jobs(int workers, int queue, long deadline, int retained, long ttl) {
        return new ReviewJobService(review, workers, queue, deadline, retained, ttl);
    }

    static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) fail("Condition did not become true");
            TimeUnit.MILLISECONDS.sleep(2);
        }
    }
}
