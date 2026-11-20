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
    void shouldEvictOldestTerminalResultInsteadOfRejectingNewWork() throws Exception {
        when(review.analyzeGame("*", 12)).thenReturn(result);
        try (ReviewJobService jobs = jobs(1, 1, 5000, 1, 60000)) {
            String first = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(first).state() == ReviewJobState.SUCCEEDED);
            String second = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(second).state() == ReviewJobState.SUCCEEDED);
            assertEquals(404, assertThrows(ReviewJobException.class,
                    () -> jobs.status(first)).error().status());
            assertSame(result, jobs.result(second));
        }
    }

    @Test
    void shouldEvictByFinishOrderRatherThanSubmissionOrder() throws Exception {
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch releaseSlow = new CountDownLatch(1);
        when(review.analyzeGame("slow", 12)).thenAnswer(invocation -> {
            slowStarted.countDown();
            assertTrue(releaseSlow.await(5, TimeUnit.SECONDS));
            return result;
        });
        when(review.analyzeGame("fast", 12)).thenReturn(result);
        try (ReviewJobService jobs = jobs(2, 2, 5000, 2, 60000)) {
            String slow = jobs.submit(new GameReviewRequest("slow", 12)).id();
            assertTrue(slowStarted.await(2, TimeUnit.SECONDS));
            String fast = jobs.submit(new GameReviewRequest("fast", 12)).id();
            await(() -> jobs.status(fast).state() == ReviewJobState.SUCCEEDED);
            releaseSlow.countDown();
            await(() -> jobs.status(slow).state() == ReviewJobState.SUCCEEDED);

            String newest = jobs.submit(new GameReviewRequest("fast", 12)).id();
            await(() -> jobs.status(newest).state() == ReviewJobState.SUCCEEDED);

            // The earlier-finishing record goes first even though it was submitted later.
            assertEquals(404, assertThrows(ReviewJobException.class,
                    () -> jobs.status(fast)).error().status());
            assertEquals(ReviewJobState.SUCCEEDED, jobs.status(slow).state());
            assertSame(result, jobs.result(slow));
            assertEquals(ReviewJobState.SUCCEEDED, jobs.status(newest).state());
        } finally { releaseSlow.countDown(); }
    }

    @Test
    void shouldPreserveActiveReviewsAndRejectOnlyWhenEverySlotIsActive() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result;
        });
        try (ReviewJobService jobs = jobs(1, 1, 5000, 1, 60000)) {
            String running = jobs.submit(new GameReviewRequest("*", 12)).id();
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertEquals("REVIEW_JOB_CAPACITY", assertThrows(ReviewJobException.class,
                    () -> jobs.submit(new GameReviewRequest("*", 12))).error().code());
            assertEquals(ReviewJobState.RUNNING, jobs.status(running).state());
            release.countDown();
            await(() -> jobs.status(running).state() == ReviewJobState.SUCCEEDED);

            String replacement = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(replacement).state() == ReviewJobState.SUCCEEDED);
            assertEquals(404, assertThrows(ReviewJobException.class,
                    () -> jobs.status(running)).error().status());
        } finally { release.countDown(); }
    }

    @Test
    void shouldEvictTerminalResultsWithoutTouchingActiveWork() throws Exception {
        CountDownLatch runningStarted = new CountDownLatch(1);
        CountDownLatch releaseRunning = new CountDownLatch(1);
        when(review.analyzeGame("done", 12)).thenReturn(result);
        when(review.analyzeGame("running", 12)).thenAnswer(invocation -> {
            runningStarted.countDown();
            assertTrue(releaseRunning.await(5, TimeUnit.SECONDS));
            return result;
        });
        when(review.analyzeGame("new", 12)).thenReturn(result);
        try (ReviewJobService jobs = jobs(2, 2, 5000, 2, 60000)) {
            String done = jobs.submit(new GameReviewRequest("done", 12)).id();
            await(() -> jobs.status(done).state() == ReviewJobState.SUCCEEDED);
            String running = jobs.submit(new GameReviewRequest("running", 12)).id();
            assertTrue(runningStarted.await(2, TimeUnit.SECONDS));

            String fresh = jobs.submit(new GameReviewRequest("new", 12)).id();
            await(() -> jobs.status(fresh).state() == ReviewJobState.SUCCEEDED);

            assertEquals(404, assertThrows(ReviewJobException.class,
                    () -> jobs.status(done)).error().status());
            assertEquals(ReviewJobState.RUNNING, jobs.status(running).state());
            releaseRunning.countDown();
            await(() -> jobs.status(running).state() == ReviewJobState.SUCCEEDED);
            assertSame(result, jobs.result(running));
        } finally { releaseRunning.countDown(); }
    }

    @Test
    void shouldRejectQueueSaturationWithoutDisturbingAdmittedReviews() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result;
        });
        try (ReviewJobService jobs = jobs(1, 1, 5000, 100, 60000)) {
            String running = jobs.submit(new GameReviewRequest("running", 12)).id();
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            String queued = jobs.submit(new GameReviewRequest("queued", 12)).id();
            assertEquals(ReviewJobState.QUEUED, jobs.status(queued).state());

            assertEquals("REVIEW_QUEUE_FULL", assertThrows(ReviewJobException.class,
                    () -> jobs.submit(new GameReviewRequest("excess", 12))).error().code());
            assertEquals(ReviewJobState.RUNNING, jobs.status(running).state());
            assertEquals(ReviewJobState.QUEUED, jobs.status(queued).state());

            release.countDown();
            await(() -> jobs.status(queued).state() == ReviewJobState.SUCCEEDED);
            verify(review, never()).analyzeGame("excess", 12);
        } finally { release.countDown(); }
    }

    @Test
    void shouldExpireTerminalResultsAfterRetentionAndAllowResubmission() throws Exception {
        when(review.analyzeGame("*", 12)).thenReturn(result);
        try (ReviewJobService jobs = jobs(1, 1, 5000, 10, 50)) {
            String id = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(id).state() == ReviewJobState.SUCCEEDED);
            await(() -> {
                try { jobs.status(id); return false; }
                catch (ReviewJobException exception) { return exception.error().status() == 404; }
            });
            String next = jobs.submit(new GameReviewRequest("*", 12)).id();
            await(() -> jobs.status(next).state() == ReviewJobState.SUCCEEDED);
            assertSame(result, jobs.result(next));
        }
    }

    @Test
    void shouldKeepOneConsistentOutcomeWhenCancellationRacesCompletion() throws Exception {
        int rounds = 40;
        CyclicBarrier[] gates = new CyclicBarrier[rounds];
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(invocation -> {
            gates[Integer.parseInt(invocation.getArgument(0))].await(5, TimeUnit.SECONDS);
            return result;
        });
        try (ReviewJobService jobs = jobs(2, 8, 5000, 100, 60000)) {
            for (int round = 0; round < rounds; round++) {
                gates[round] = new CyclicBarrier(2);
                String id = jobs.submit(new GameReviewRequest(Integer.toString(round), 12)).id();
                await(() -> jobs.status(id).state() == ReviewJobState.RUNNING);

                gates[round].await(5, TimeUnit.SECONDS); // release the worker into completion
                ReviewJobResponse cancellation = jobs.cancel(id);
                await(() -> jobs.status(id).state().terminal());

                ReviewJobState outcome = jobs.status(id).state();
                assertEquals(outcome, cancellation.state());
                assertTrue(outcome == ReviewJobState.SUCCEEDED || outcome == ReviewJobState.CANCELLED,
                        "Unexpected terminal state " + outcome);
                if (outcome == ReviewJobState.SUCCEEDED) {
                    assertSame(result, jobs.result(id));
                } else {
                    assertEquals("JOB_CANCELLED", assertThrows(ReviewJobException.class,
                            () -> jobs.result(id)).error().code());
                }
                assertEquals(outcome, jobs.cancel(id).state(), "Repeated cancellation must be idempotent");
            }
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
