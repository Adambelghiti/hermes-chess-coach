package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.List;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewOwnershipQuotaTest {
    private void as(String name) {
        Authentication auth = mock(Authentication.class);
        when(auth.isAuthenticated()).thenReturn(true); when(auth.getName()).thenReturn(name);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void synchronousAndAsynchronousWorkShareAtomicCallerQuota() throws Exception {
        var review = mock(GameReviewService.class);
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        when(review.analyzeGame(anyString(), anyInt())).thenAnswer(call -> {
            entered.countDown(); release.await(5, TimeUnit.SECONDS); return new GameAnalysisResponse(0, List.of(), List.of());
        });
        try (var jobs = new ReviewJobService(review, 1, 2, 10000, 20, 60000, 1)) {
            as("alice"); String first = jobs.submit(new GameReviewRequest("*", 12)).id();
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertEquals("CALLER_JOB_QUOTA", assertThrows(ReviewJobException.class,
                    () -> jobs.analyze(new GameReviewRequest("*", 12))).error().code());
            as("bob");
            assertEquals(403, assertThrows(ReviewJobException.class, () -> jobs.cancel(first)).error().status());
            String second = jobs.submit(new GameReviewRequest("*", 12)).id();
            jobs.cancel(second);
            as("alice"); jobs.cancel(first);
            release.countDown();
        } finally { release.countDown(); }
    }

    @Test void asynchronousDeadlineIncludesTimeBeforeAdmission() throws Exception {
        var review = mock(GameReviewService.class);
        try (var jobs = new ReviewJobService(review, 1, 1, 100, 10, 60000, 1)) {
            as("alice");
            var job = jobs.submit(new GameReviewRequest("*", 12), System.nanoTime() - TimeUnit.SECONDS.toNanos(1));
            assertEquals(ReviewJobState.TIMED_OUT, job.state());
            assertEquals(504, assertThrows(ReviewJobException.class, () -> jobs.result(job.id())).error().status());
            verifyNoInteractions(review);
        }
    }
}
