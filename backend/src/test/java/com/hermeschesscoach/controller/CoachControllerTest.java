package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.dto.CoachPuzzle;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.service.CoachAccountService;
import com.hermeschesscoach.service.CoachIngestionService;
import com.hermeschesscoach.service.CoachInsightsService;
import com.hermeschesscoach.service.CoachNarrativeService;
import com.hermeschesscoach.service.CoachPuzzleService;
import com.hermeschesscoach.service.CoachStore;
import com.hermeschesscoach.service.PracticeGameService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// An existing file keeps this HTTP test deterministic without requiring Stockfish.
@TestPropertySource(properties = "stockfish.path=./pom.xml")
@WebMvcTest(CoachController.class)
@org.springframework.security.test.context.support.WithMockUser("alice")
class CoachControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private CoachAccountService accounts;
    @MockitoBean private CoachStore store;
    @MockitoBean private CoachInsightsService insights;
    @MockitoBean private CoachNarrativeService narrative;
    @MockitoBean private CoachIngestionService ingestion;
    @MockitoBean private PracticeGameService practice;
    @MockitoBean private CoachPuzzleService puzzles;

    @Test
    void shouldReturnCoachStatus() throws Exception {
        mockMvc.perform(get("/api/coach/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("Hermes Chess Coach"))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.engine").value("CONFIGURED"))
                .andExpect(jsonPath("$.version").value("0.1.0"));
    }

    @Test
    void shouldPassTheSelectedDateToTheInsightsService() throws Exception {
        LocalDate date = LocalDate.of(2025, 12, 31);
        when(store.load()).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        when(insights.build(any(), any(), isNull(), isNull(), eq(date), eq(30)))
                .thenReturn(emptyInsights("2025-12-31"));

        mockMvc.perform(get("/api/coach/insights").param("date", "2025-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2025-12-31"));

        verify(insights).build(any(), any(), isNull(), isNull(), eq(date), eq(30));
    }

    @Test
    void shouldReturnTheNarrativeForTheSelectedDate() throws Exception {
        LocalDate date = LocalDate.of(2025, 12, 31);
        when(store.load()).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        CoachInsightsResponse report = emptyInsights("2025-12-31");
        when(insights.build(any(), any(), isNull(), isNull(), eq(date))).thenReturn(report);
        when(narrative.narrate(report)).thenReturn(new CoachNarrativeResponse(
                "2025-12-31", "RULE_BASED", "Training focus: Tactics",
                "Solve ten puzzles.", List.of("Ten puzzles (10 min)."), "2025-12-31T00:00:00Z"));

        mockMvc.perform(get("/api/coach/narrative").param("date", "2025-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("RULE_BASED"))
                .andExpect(jsonPath("$.headline").value("Training focus: Tactics"))
                .andExpect(jsonPath("$.drills[0]").value("Ten puzzles (10 min)."));
    }

    @Test
    void shouldPassTheTrendWindowToTheInsightsService() throws Exception {
        when(store.load()).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        when(insights.build(any(), any(), isNull(), isNull(), isNull(), eq(7)))
                .thenReturn(emptyInsights("2026-01-01"));

        mockMvc.perform(get("/api/coach/insights").param("trendDays", "7"))
                .andExpect(status().isOk());

        verify(insights).build(any(), any(), isNull(), isNull(), isNull(), eq(7));
    }

    @Test
    void shouldListDuePuzzles() throws Exception {
        when(puzzles.list(true, null, null, null, null)).thenReturn(
                new CoachPuzzlesResponse(List.of(puzzle()), 1, 1));

        mockMvc.perform(get("/api/coach/puzzles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.due").value(1))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.puzzles[0].id").value("puzzle-1"))
                .andExpect(jsonPath("$.puzzles[0].fen").value("fen"));
    }

    @Test
    void shouldSubmitAPuzzleAttempt() throws Exception {
        when(puzzles.attempt("puzzle-1", "e2e4")).thenReturn(
                new CoachPuzzleAttemptResponse("puzzle-1", true, "e2e4", "e2e4",
                        List.of("e2e4"), List.of("e4"), 25, null, "Correct.", puzzle()));

        mockMvc.perform(post("/api/coach/puzzles/puzzle-1/attempt")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType("application/json")
                        .content("{\"uci\":\"e2e4\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.bestMove").value("e2e4"))
                .andExpect(jsonPath("$.lineSan[0]").value("e4"));
    }

    private static CoachPuzzle puzzle() {
        return new CoachPuzzle("puzzle-1", "https://chess.com/game/1", "alice", "WHITE",
                "bob", 1500, "2026-01-01T10:00:00Z", 11, 21, "fen", "h4", "h2h4",
                "BLUNDER", 320, "MIDDLEGAME", List.of("HANGING_PIECE"),
                null, 0, 0, 0, true);
    }

    private static CoachInsightsResponse emptyInsights(String date) {
        return new CoachInsightsResponse(
                List.of("alice"), null, date, 0, 0, null, null, null, null,
                null, null, null, null, null, null);
    }
}
