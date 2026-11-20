package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.concurrent.*;
import java.io.IOException;
import jakarta.servlet.AsyncEvent;
import org.springframework.mock.web.MockAsyncContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SynchronousReviewAdmissionTest {
    private final GameReviewService review = mock(GameReviewService.class);
    private final GameAnalysisResponse result = new GameAnalysisResponse(0, List.of(), List.of(),
            new GameStatisticsService().summarize(List.of()));

    private MockMvc mvc(ReviewJobService jobs) {
        return MockMvcBuilders.standaloneSetup(new GameReviewController(jobs))
                .setControllerAdvice(new GameReviewExceptionHandler()).build();
    }

    private MvcResult submit(MockMvc mvc) throws Exception {
        return mvc.perform(post("/api/reviews/analyze").contentType("application/json")
                .content("{\"pgn\":\"*\"}"))
                .andExpect(request().asyncStarted()).andReturn();
    }

    private org.springframework.test.web.servlet.ResultActions complete(MockMvc mvc, MvcResult request) throws Exception {
        request.getAsyncResult(2000);
        return mvc.perform(asyncDispatch(request));
    }

    @Test
    void sharesQueueWithAsyncAndDoesNotHoldServletThreadOrRetainSyncResults() throws Exception {
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result;
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 1, 1, 10000, 1, 10000)) {
            MockMvc mvc = mvc(jobs);
            MvcResult sync = submit(mvc);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            ReviewJobResponse async = jobs.submit(new GameReviewRequest("*", null));
            mvc.perform(post("/api/reviews/analyze").contentType("application/json").content("{\"pgn\":\"*\"}"))
                    .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("REVIEW_QUEUE_FULL"));
            release.countDown();
            complete(mvc, sync).andExpect(status().isOk())
                    .andExpect(jsonPath("$.statistics.white.moveCount").value(0))
                    .andExpect(jsonPath("$.id").doesNotExist());
            // The retained async record fills retention, but must not reject synchronous work.
            MvcResult another = submit(mvc);
            complete(mvc, another).andExpect(status().isOk());
            assertNotNull(jobs.status(async.id()));
        } finally { release.countDown(); }
    }

    @Test
    void queuedSyncExpiresWithoutEverRunningAndRunningAsyncIsInterrupted() throws Exception {
        CountDownLatch started = new CountDownLatch(1), interrupted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            started.countDown();
            try { new CountDownLatch(1).await(); }
            catch (InterruptedException failure) {
                interrupted.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
                throw failure;
            }
            return result;
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 1, 1, 200, 10, 10000)) {
            jobs.submit(new GameReviewRequest("*", null));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            MockMvc mvc = mvc(jobs);
            MvcResult queued = submit(mvc);
            assertTrue(interrupted.await(2, TimeUnit.SECONDS));
            queued.getAsyncResult(2000);
            mvc.perform(asyncDispatch(queued)).andExpect(status().isGatewayTimeout())
                    .andExpect(jsonPath("$.code").value("JOB_TIMEOUT"));
            verify(review, times(1)).analyzeGame("*", 12);
            release.countDown();
        } finally { release.countDown(); }
    }

    @Test
    void containerDisconnectCancelsOnlyItsOwnReview() throws Exception {
        CountDownLatch started = new CountDownLatch(1), interrupted = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            started.countDown();
            try { new CountDownLatch(1).await(); }
            catch (InterruptedException failure) { interrupted.countDown(); throw failure; }
            return result;
        }).thenReturn(result);
        try (ReviewJobService jobs = new ReviewJobService(review, 1, 1, 10000, 10, 10000)) {
            MockMvc mvc = mvc(jobs);
            MvcResult running = submit(mvc);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            MockAsyncContext context = (MockAsyncContext) running.getRequest().getAsyncContext();
            for (var listener : context.getListeners())
                listener.onError(new AsyncEvent(context, new IOException("private disconnect diagnostic")));
            assertTrue(interrupted.await(2, TimeUnit.SECONDS));
            // A disconnected socket cannot promise an HTTP body; inspect the sanitized outcome.
            ReviewJobException failure = assertInstanceOf(ReviewJobException.class, running.getAsyncResult(2000));
            assertEquals("ENGINE_UNAVAILABLE", failure.error().code());
            assertEquals(503, failure.error().status());
            complete(mvc, submit(mvc)).andExpect(status().isOk());
        }
    }

    @Test
    void simultaneousSyncBurstHasExactlyBoundedAdmission() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result;
        });
        try (ReviewJobService jobs = new ReviewJobService(review, 2, 8, 10000, 100, 10000);
             ExecutorService callers = Executors.newFixedThreadPool(20)) {
            MockMvc mvc = mvc(jobs);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<MvcResult>> requests = new java.util.ArrayList<>();
            for (int i = 0; i < 20; i++) requests.add(callers.submit(() -> {
                go.await();
                return mvc.perform(post("/api/reviews/analyze").contentType("application/json")
                        .content("{\"pgn\":\"*\"}")).andReturn();
            }));
            go.countDown();
            List<MvcResult> admitted = new java.util.ArrayList<>();
            for (Future<MvcResult> request : requests) {
                MvcResult response = request.get(2, TimeUnit.SECONDS);
                if (response.getRequest().isAsyncStarted()) admitted.add(response);
                else assertEquals(503, response.getResponse().getStatus());
            }
            assertEquals(10, admitted.size());
            release.countDown();
            for (MvcResult response : admitted) complete(mvc, response).andExpect(status().isOk());
        } finally { release.countDown(); }
    }

    @Test
    void runningSyncDeadlineInterruptsWorkAndRecoversCapacity() throws Exception {
        CountDownLatch started = new CountDownLatch(1), interrupted = new CountDownLatch(1);
        when(review.analyzeGame("*", 12)).thenAnswer(call -> {
            started.countDown();
            try { new CountDownLatch(1).await(); }
            catch (InterruptedException failure) { interrupted.countDown(); throw failure; }
            return result;
        }).thenReturn(result);
        try (ReviewJobService jobs = new ReviewJobService(review, 1, 1, 200, 10, 10000)) {
            MockMvc mvc = mvc(jobs);
            MvcResult running = submit(mvc);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            running.getAsyncResult(2000);
            mvc.perform(asyncDispatch(running)).andExpect(status().isGatewayTimeout())
                    .andExpect(jsonPath("$.code").value("JOB_TIMEOUT"));
            assertTrue(interrupted.await(2, TimeUnit.SECONDS));
            complete(mvc, submit(mvc)).andExpect(status().isOk());
        }
    }
}
