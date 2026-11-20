package com.hermeschesscoach.controller;

import com.hermeschesscoach.AuthenticatedBackendTest;
import com.hermeschesscoach.service.StockfishService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HealthHttpTest extends AuthenticatedBackendTest {
    @Autowired MockMvc mvc;
    @MockitoBean StockfishService engine;
    @Test void unavailableEngineAffectsReadinessNotLivenessAndDetailsStayPrivate() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN")).andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/metrics").header("Authorization", bearer("ops"))).andExpect(status().isOk());
    }
}
