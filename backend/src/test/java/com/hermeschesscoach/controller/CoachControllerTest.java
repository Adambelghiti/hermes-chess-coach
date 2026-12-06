package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachFollowUpResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.dto.CoachPuzzle;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.dto.CoachTrainingDrill;
import com.hermeschesscoach.dto.CoachTrainingPlan;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.service.CoachAccountService;
import com.hermeschesscoach.service.CoachDemoService;
import com.hermeschesscoach.service.CoachIngestionService;
import com.hermeschesscoach.service.CoachInsightsService;
import com.hermeschesscoach.service.CoachNarrativeService;
import com.hermeschesscoach.service.CoachPuzzleService;
import com.hermeschesscoach.service.CoachReportCache;
import com.hermeschesscoach.service.CoachStore;
import com.hermeschesscoach.service.CoachTrainingService;
import com.hermeschesscoach.service.PracticeGameService;
import org.junit.jupiter.api.BeforeEach;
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
    @MockitoBean private CoachReportCache cache;
    @MockitoBean private CoachDemoService demo;
    @MockitoBean private CoachTrainingService training;

    @BeforeEach
    void cachePassesThrough() {
        when(cache.insights(any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), any())).thenAnswer(call ->
                ((java.util.function.Supplier<?>) call.getArgument(6)).get());
        when(cache.narrative(any(), any(), any(), any(), any(), any())).thenAnswer(call ->
                ((java.util.function.Supplier<?>) call.getArgument(5)).get());
        when(demo.accounts(any())).thenAnswer(call -> call.getArgument(0));
        when(demo.refresh(any())).thenAnswer(call -> call.getArgument(0));
        when(demo.insights(any())).thenAnswer(call -> call.getArgument(0));
        when(demo.brilliants(any())).thenAnswer(call -> call.getArgument(0));
        when(demo.puzzles(any())).thenAnswer(call -> call.getArgument(0));
        when(demo.attempt(any())).thenAnswer(call -> call.getArgument(0));
        when(demo.compare(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void shouldRefuseRefreshInReadOnlyDemo() throws Exception {
        org.mockito.Mockito.doThrow(new com.hermeschesscoach.service.CoachDemoReadOnlyException(
                        "Refresh"))
                .when(demo).requireWritable("Refresh");

        mockMvc.perform(post("/api/coach/refresh")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DEMO_READ_ONLY"));
    }

    @Test
    void shouldReportTheOwnersRefreshStatus() throws Exception {
        when(store.load("alice")).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        when(accounts.configured()).thenReturn(true);
        when(ingestion.status("alice")).thenReturn(new com.hermeschesscoach.dto.CoachRefreshStatus(
                "RUNNING", 1, 3, "Fetching", "2026-01-01T00:00:00Z", null, List.of("alice")));

        mockMvc.perform(get("/api/coach/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refresh.state").value("RUNNING"))
                .andExpect(jsonPath("$.refresh.completed").value(1));

        verify(ingestion).status("alice");
    }

    @Test
    void shouldReturnTheDailyTrainingPlan() throws Exception {
        when(training.plan("alice", null, null, null)).thenReturn(trainingPlan());

        mockMvc.perform(get("/api/coach/training"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-01-01"))
                .andExpect(jsonPath("$.drills[0].id").value("TACTICS"))
                .andExpect(jsonPath("$.drills[0].currentShare").value(100))
                .andExpect(jsonPath("$.drills[0].nextDayShare").value(50));
    }

    @Test
    void shouldMarkADrillCompleteAndReturnTheUpdatedPlan() throws Exception {
        LocalDate date = LocalDate.of(2026, 1, 1);
        when(training.complete(eq("alice"), eq(date), eq("TACTICS"), isNull(), isNull()))
                .thenReturn(trainingPlan());

        mockMvc.perform(post("/api/coach/training/complete")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"drillId\":\"TACTICS\",\"date\":\"2026-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.drills[0].completedToday").value(true));

        verify(training).complete(eq("alice"), eq(date), eq("TACTICS"), isNull(), isNull());
    }

    @Test
    void shouldRejectATrainingCompletionWithoutADrill() throws Exception {
        mockMvc.perform(post("/api/coach/training/complete")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-01-01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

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
        when(store.load("alice")).thenReturn(CoachDataset.empty());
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
        when(store.load("alice")).thenReturn(CoachDataset.empty());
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
    void shouldAnswerAConstrainedFollowUpQuestion() throws Exception {
        LocalDate date = LocalDate.of(2025, 12, 31);
        when(store.load("alice")).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        CoachInsightsResponse report = emptyInsights("2025-12-31");
        when(insights.build(any(), any(), isNull(), isNull(), eq(date))).thenReturn(report);
        when(narrative.followUp(report, "How are my tactics?")).thenReturn(
                new CoachFollowUpResponse("How are my tactics?", "Tactics account for 50%.",
                        "RULE_BASED", List.of("tactics", "training plan")));

        mockMvc.perform(post("/api/coach/narrative/follow-up")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How are my tactics?\",\"date\":\"2025-12-31\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Tactics account for 50%."))
                .andExpect(jsonPath("$.topics[0]").value("tactics"));
    }

    @Test
    void shouldRejectAFollowUpWithoutAQuestion() throws Exception {
        mockMvc.perform(post("/api/coach/narrative/follow-up")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2025-12-31\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void shouldPassTheTrendWindowToTheInsightsService() throws Exception {
        when(store.load("alice")).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        when(insights.build(any(), any(), isNull(), isNull(), isNull(), eq(7)))
                .thenReturn(emptyInsights("2026-01-01"));

        mockMvc.perform(get("/api/coach/insights").param("trendDays", "7"))
                .andExpect(status().isOk());

        verify(insights).build(any(), any(), isNull(), isNull(), isNull(), eq(7));
    }

    @Test
    void shouldScopeDatasetLoadsToTheAuthenticatedOwner() throws Exception {
        when(store.load("alice")).thenReturn(CoachDataset.empty());
        when(accounts.accounts()).thenReturn(List.of("alice"));
        when(insights.build(any(), any(), isNull(), isNull(), isNull(), eq(30)))
                .thenReturn(emptyInsights("2026-01-01"));

        mockMvc.perform(get("/api/coach/insights"))
                .andExpect(status().isOk());

        verify(store).load("alice");
    }

    @Test
    void shouldListDuePuzzles() throws Exception {
        when(puzzles.list("alice", true, null, null, null, null)).thenReturn(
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
        when(puzzles.attempt("alice", "puzzle-1", "e2e4")).thenReturn(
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

    private static CoachTrainingPlan trainingPlan() {
        return new CoachTrainingPlan("2026-01-01", List.of(new CoachTrainingDrill(
                "TACTICS", "TACTICS", "Tactics", "Solve ten puzzles (10 min).",
                true, 1, 1, 100.0, 50.0)), 1, 1, 1);
    }

    private static CoachInsightsResponse emptyInsights(String date) {
        return new CoachInsightsResponse(
                List.of("alice"), null, date, 0, 0, null, null, null, null,
                null, null, null, null, null, null);
    }
}
