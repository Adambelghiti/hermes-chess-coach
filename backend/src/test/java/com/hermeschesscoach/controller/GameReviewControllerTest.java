package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.service.GameReviewService;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameReviewControllerTest {

    private final GameReviewService service =
            mock(GameReviewService.class);

    private final GameReviewController controller =
            new GameReviewController(service);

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

        GameAnalysisResponse result =
                controller.analyzeGame(
                        new GameReviewRequest(pgn, null)
                );

        assertSame(expected, result);

        verify(service).analyzeGame(pgn, 12);
    }

    @Test
    void shouldUseRequestedDepth()
            throws Exception {

        String pgn = "1. e4 e5 *";

        controller.analyzeGame(
                new GameReviewRequest(pgn, 16)
        );

        verify(service).analyzeGame(pgn, 16);
    }

    @Test
    void shouldRejectMissingPgn() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.analyzeGame(
                                new GameReviewRequest(" ", 12)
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
                                )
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
                        )
                )
        );

        verifyNoInteractions(service);
    }
}