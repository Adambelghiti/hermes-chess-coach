package com.hermeschesscoach.controller;

import com.hermeschesscoach.AuthenticatedBackendTest;
import com.hermeschesscoach.service.ChessComService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.security.test.context.support.WithMockUser("alice")
class ChessPlayerHttpTest extends AuthenticatedBackendTest {

    private static final String INTERNAL = "D:/private/upstream secret diagnostic";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChessComService chessCom;

    @Test
    void mapsOversizedUpstreamResponseToDistinctGatewayError() throws Exception {
        when(chessCom.getMonthlyGames("hikaru", 2024, 1)).thenThrow(
                new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Chess.com response exceeds the configured limit"));

        mvc.perform(get("/api/players/hikaru/games/2024/1"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.code").value("UPSTREAM_RESPONSE_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value("Chess.com response exceeds the configured limit"))
                .andExpect(jsonPath("$.*", hasSize(3)));
    }

    @Test
    void mapsMissingUpstreamResourceToNotFoundEnvelope() throws Exception {
        when(chessCom.getPlayer("nobody")).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Chess.com resource not found"));

        mvc.perform(get("/api/players/nobody"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("PLAYER_NOT_FOUND"));
    }

    @Test
    void rejectsNonNumericArchiveDateAsBadRequest() throws Exception {
        mvc.perform(get("/api/players/hikaru/games/not-a-year/1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void sanitizesUnexpectedPlayerFailures() throws Exception {
        when(chessCom.getPlayer("alice")).thenThrow(new IllegalStateException(INTERNAL));

        mvc.perform(get("/api/players/alice"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString(INTERNAL))))
                .andExpect(content().string(not(containsString("Exception"))));
    }
}
