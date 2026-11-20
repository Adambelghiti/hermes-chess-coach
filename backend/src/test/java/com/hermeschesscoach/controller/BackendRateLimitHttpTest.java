package com.hermeschesscoach.controller;

import com.hermeschesscoach.AuthenticatedBackendTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "hermes.rate.reviews-per-minute=1")
class BackendRateLimitHttpTest extends AuthenticatedBackendTest {
    @Autowired MockMvc mvc;
    @Test void reviewQuotaReturns429RetryAfterWithoutAffectingAnotherIdentity() throws Exception {
        mvc.perform(post("/api/reviews/jobs").header("Authorization", bearer("alice"))
                .contentType("application/json").content("{\"pgn\":\"*\"}")).andExpect(status().isAccepted());
        mvc.perform(post(java.net.URI.create("/api/reviews/%6Aobs")).header("Authorization", bearer("alice"))
                        .contentType("application/json").content("{\"pgn\":\"*\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        mvc.perform(post("/api/reviews/jobs").header("Authorization", bearer("bob"))
                .contentType("application/json").content("{\"pgn\":\"*\"}")).andExpect(status().isAccepted());
    }
}
