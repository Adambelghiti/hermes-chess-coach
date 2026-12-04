package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.service.CoachAccountService;
import com.hermeschesscoach.service.CoachIngestionService;
import com.hermeschesscoach.service.CoachInsightsService;
import com.hermeschesscoach.service.CoachNarrativeService;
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
        when(insights.build(any(), any(), isNull(), isNull(), eq(date)))
                .thenReturn(emptyInsights("2025-12-31"));

        mockMvc.perform(get("/api/coach/insights").param("date", "2025-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2025-12-31"));

        verify(insights).build(any(), any(), isNull(), isNull(), eq(date));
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

    private static CoachInsightsResponse emptyInsights(String date) {
        return new CoachInsightsResponse(
                List.of("alice"), null, date, 0, 0, null, null, null, null,
                null, null, null, null, null, null);
    }
}
