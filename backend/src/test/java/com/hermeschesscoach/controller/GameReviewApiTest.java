package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GameReviewApiTest {

    private final PgnParsingService parser = mock(PgnParsingService.class);
    private final StockfishService engine = mock(StockfishService.class);
    private final SacrificeDetectionService sacrifices = mock(SacrificeDetectionService.class);
    private final ExpectedPointsService expectedPoints = new ExpectedPointsService();
    private final GameReviewService service = new GameReviewService(
            parser, engine,
            new GameAnalysisService(engine, new MoveAnalysisService(), expectedPoints),
            new AdvancedMoveAnalysisService(engine, sacrifices,
                    new BrilliantMoveService(expectedPoints, new MaterialEvaluationService())),
            new GameStatisticsService());
    private final ReviewJobService jobs = new ReviewJobService(service, 1, 1, 5000, 10, 10000);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new GameReviewController(jobs)).build();

    @AfterEach
    void close() { jobs.close(); }

    private ResultActions review(String pgn) throws Exception {
        var initial = mvc.perform(post("/api/reviews/analyze")
                .contentType(MediaType.APPLICATION_JSON).content("{\"pgn\":\"" + pgn + "\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        initial.getAsyncResult(5000);
        return mvc.perform(asyncDispatch(initial));
    }

    @Test
    void shouldExposeStatisticsAlongsideExistingReviewFields() throws Exception {
        when(parser.getPlayedMoves("game")).thenReturn(List.of(
                new PlayedMove(1, 1, "WHITE", "Alice", 1500, "e2e4", "e4", "f0", "f1"),
                new PlayedMove(2, 1, "BLACK", "Bob", 1600, "e7e5", "e5", "f1", "f2")));
        when(engine.evaluate("f0", 12)).thenReturn(new StockfishEvaluationResponse("e2e4", 50, null, 12));
        when(engine.evaluate("f1", 12)).thenReturn(new StockfishEvaluationResponse("e7e5", 120, null, 12));
        when(engine.evaluate("f2", 12)).thenReturn(new StockfishEvaluationResponse("g1f3", -100, null, 12));
        when(sacrifices.detectSacrifices(any())).thenReturn(List.of());

        review("game")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(2))
                .andExpect(jsonPath("$.positions[2]").value("f2"))
                .andExpect(jsonPath("$.moves[0].move.san").value("e4"))
                .andExpect(jsonPath("$.moves[0].analysis.centipawnLoss").value(170))
                .andExpect(jsonPath("$.moves[1].analysis.classification").value("BEST"))
                .andExpect(jsonPath("$.statistics.white.playerName").value("Alice"))
                .andExpect(jsonPath("$.statistics.black.playerRating").value(1600))
                .andExpect(jsonPath("$.statistics.white.moveCount").value(1))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(1))
                .andExpect(jsonPath("$.statistics.white.classificationCounts.MISTAKE").value(1))
                .andExpect(jsonPath("$.statistics.black.classificationCounts.BEST").value(1))
                .andExpect(jsonPath("$.statistics.white.classificationCounts.BRILLIANT").value(0))
                .andExpect(jsonPath("$.statistics.white.centipawnLossCount").value(1))
                .andExpect(jsonPath("$.statistics.white.averageCentipawnLoss").value(170.0))
                .andExpect(jsonPath("$.statistics.black.averageCentipawnLoss").value(20.0))
                .andExpect(jsonPath("$.statistics.white.expectedPointsLossCount").value(1))
                .andExpect(jsonPath("$.statistics.white.averageExpectedPointsLoss").value(
                        closeTo(expectedPoints.calculateExpectedPointsLoss(50, 120), 1e-12), Double.class))
                .andExpect(jsonPath("$.statistics.white.accuracy").doesNotExist());
    }

    @Test
    void shouldSerializeMateLossWithoutCentipawnAverage() throws Exception {
        when(parser.getPlayedMoves("mate")).thenReturn(List.of(
                new PlayedMove(1, 1, "WHITE", "Alice", null, "e2e4", "e4", "f0", "f1")));
        when(engine.evaluate("f0", 12)).thenReturn(new StockfishEvaluationResponse("e2e4", null, 3, 12));
        when(engine.evaluate("f1", 12)).thenReturn(new StockfishEvaluationResponse("e7e5", null, 2, 12));

        review("mate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moves[0].analysis.beforeMateIn").value(3))
                .andExpect(jsonPath("$.moves[0].analysis.afterMateIn").value(2))
                .andExpect(jsonPath("$.statistics.white.centipawnLossCount").value(0))
                .andExpect(jsonPath("$.statistics.white.averageCentipawnLoss").value(nullValue()))
                .andExpect(jsonPath("$.statistics.white.expectedPointsLossCount").value(1))
                .andExpect(jsonPath("$.statistics.white.averageExpectedPointsLoss").value(1.0))
                .andExpect(jsonPath("$.statistics.white.classificationCounts.BLUNDER").value(1))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.black.averageExpectedPointsLoss").value(nullValue()));
    }

    @Test
    void shouldSerializeEmptyGameWithBothSidesAndNullAverages() throws Exception {
        when(parser.getPlayedMoves("empty")).thenReturn(List.of());
        when(parser.getPositionHistory("empty")).thenReturn(List.of("initial"));

        review("empty")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(0))
                .andExpect(jsonPath("$.positions[0]").value("initial"))
                .andExpect(jsonPath("$.moves").isEmpty())
                .andExpect(jsonPath("$.statistics.white.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.white.averageCentipawnLoss").value(nullValue()))
                .andExpect(jsonPath("$.statistics.black.averageExpectedPointsLoss").value(nullValue()));
        verifyNoInteractions(engine);
    }
}
