package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.service.GameReviewService;
import com.hermeschesscoach.service.ReviewJobService;
import org.junit.jupiter.api.AfterEach;
import org.springframework.web.context.request.async.DeferredResult;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameReviewControllerTest {

    private final GameReviewService service =
            mock(GameReviewService.class);

    private final ReviewJobService jobs = new ReviewJobService(service, 1, 1, 5000, 10, 10000);
    private final GameReviewController controller = new GameReviewController(jobs);

    @AfterEach
    void close() { jobs.close(); }

    private Object await(DeferredResult<GameAnalysisResponse> response) throws Exception {
        CountDownLatch completed = new CountDownLatch(1);
        response.setResultHandler(value -> completed.countDown());
        assertTrue(completed.await(2, TimeUnit.SECONDS));
        return response.getResult();
    }

    @Test
    void shouldAnalyzeGameWithDefaultDepth()
            throws Exception {

        String pgn = "1. e4 e5 *";

        GameAnalysisResponse expected =
                new GameAnalysisResponse(
                        0,
                        List.of(),
                        List.of()
                );

        when(service.analyzeGame(pgn, 12))
                .thenReturn(expected);

        Object result =
                await(controller.analyzeGame(
                        new GameReviewRequest(pgn, null), null
                ));

        assertSame(expected, result);

        verify(service).analyzeGame(pgn, 12);
    }

    @Test
    void shouldUseRequestedDepth()
            throws Exception {

        String pgn = "1. e4 e5 *";

        await(controller.analyzeGame(
                new GameReviewRequest(pgn, 16), null
        ));

        verify(service).analyzeGame(pgn, 16);
    }

    @Test
    void shouldRejectMissingPgn() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.analyzeGame(
                                new GameReviewRequest(" ", 12), null
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidDepth() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.analyzeGame(
                                new GameReviewRequest(
                                        "1. e4 *", 30
                                ), null
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectOversizedPgn() {

        String oversized = "e4 ".repeat(4000);

        assertThrows(
                ResponseStatusException.class,
                () -> controller.analyzeGame(
                        new GameReviewRequest(
                                oversized, 12
                        ), null
                )
        );

        verifyNoInteractions(service);
    }
}
