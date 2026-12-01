package com.hermeschesscoach.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// An existing file keeps this HTTP test deterministic without requiring Stockfish.
@TestPropertySource(properties = "stockfish.path=./pom.xml")
@WebMvcTest(CoachController.class)
@org.springframework.security.test.context.support.WithMockUser("alice")
class CoachControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldReturnCoachStatus() throws Exception {
        mockMvc.perform(get("/api/coach/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("Hermes Chess Coach"))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.engine").value("CONFIGURED"))
                .andExpect(jsonPath("$.version").value("0.1.0"));
    }
}
