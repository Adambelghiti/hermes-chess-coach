package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.GameReviewRequest;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.service.SacrificeDetectionService;
import com.hermeschesscoach.service.StockfishService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.*;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"review.jobs.workers=1", "review.jobs.queue-capacity=1",
        "review.jobs.deadline-millis=1000"})
@AutoConfigureMockMvc
@org.springframework.security.test.context.support.WithMockUser("alice")
class ReviewJobHttpIntegrationTest extends com.hermeschesscoach.AuthenticatedBackendTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private StockfishService engine;
    @MockitoBean private SacrificeDetectionService sacrifices;
    private final JsonMapper mapper = new JsonMapper();
    private final List<String> ids = new ArrayList<>();
    private final CountDownLatch release = new CountDownLatch(1);

    @BeforeEach
    void setup() throws Exception {
        when(engine.evaluate(anyString(), anyInt())).thenReturn(new StockfishEvaluationResponse("e2e4", 0, null, 12));
        when(sacrifices.detectSacrifices(any())).thenReturn(List.of());
    }

    @AfterEach
    void cleanup() throws Exception {
        release.countDown();
        for (String id : ids) mvc.perform(delete("/api/reviews/jobs/" + id));
    }

    @Test
    void shouldSubmitPollAndReturnUnwrappedCompatibleResult() throws Exception {
        String id = submit("[White \"Alice\"]\n[Black \"Bob\"]\n1. e4 e5 *");
        awaitTerminal(id, "SUCCEEDED");
        mvc.perform(get("/api/reviews/jobs/" + id + "/result"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.moveCount").value(2))
                .andExpect(jsonPath("$.positions", hasSize(3)))
                .andExpect(jsonPath("$.moves", hasSize(2)))
                .andExpect(jsonPath("$.statistics.white.playerName").value("Alice"))
                .andExpect(jsonPath("$.statistics.black.playerName").value("Bob"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"w", "b"})
    void shouldPreserveEmptyCustomFenInAsyncResult(String side) throws Exception {
        String fen = "7k/8/8/8/8/8/8/K7 " + side + " - - 7 10";
        String id = submit("[SetUp \"1\"]\n[FEN \"" + fen + "\"]\n*");
        awaitTerminal(id, "SUCCEEDED");
        mvc.perform(get("/api/reviews/jobs/" + id + "/result"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(0))
                .andExpect(jsonPath("$.positions", hasSize(1)))
                .andExpect(jsonPath("$.positions[0]").value(fen))
                .andExpect(jsonPath("$.statistics.white.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(0));
        verifyNoInteractions(engine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{}", "{\"pgn\":\"*\",\"depth\":17}", "{\"pgn\":\"*\",\"depth\":12.5}"})
    void shouldRejectInvalidSubmissionsWithExistingErrorFormat(String body) throws Exception {
        mvc.perform(post("/api/reviews/jobs").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Invalid review request"));
        verifyNoInteractions(engine);
    }

    @Test
    void shouldExposeParserFailureAsSanitizedJobErrorAnd400Result() throws Exception {
        String id = submit("this is not chess");
        awaitTerminal(id, "FAILED");
        mvc.perform(get("/api/reviews/jobs/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.code").value("INVALID_PGN"));
        mvc.perform(get("/api/reviews/jobs/" + id + "/result"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PGN"));
        verifyNoInteractions(engine);
    }

    @Test
    void shouldExposeEngineFailureWithoutInternalPaths() throws Exception {
        when(engine.evaluate(anyString(), anyInt())).thenThrow(new IOException("D:/private/engine.exe"));
        String id = submit("1. e4 *");
        awaitTerminal(id, "FAILED");
        mvc.perform(get("/api/reviews/jobs/" + id + "/result"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ENGINE_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("private"))));
    }

    @Test
    void shouldBoundQueueAndSupportQueuedAndRunningCancellation() throws Exception {
        CountDownLatch entered = blockEngine();
        String running = submit("1. e4 *");
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        String queued = submit("1. d4 *");
        mvc.perform(get("/api/reviews/jobs/" + queued + "/result"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("JOB_NOT_READY"));
        mvc.perform(post("/api/reviews/jobs").contentType(MediaType.APPLICATION_JSON).content(body("1. c4 *")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("REVIEW_QUEUE_FULL"));
        mvc.perform(delete("/api/reviews/jobs/" + queued))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CANCELLED"));
        mvc.perform(delete("/api/reviews/jobs/" + running))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CANCELLED"));
        mvc.perform(get("/api/reviews/jobs/" + running + "/result"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("JOB_CANCELLED"));
    }

    @Test
    void shouldReturn504ForWholeJobDeadline() throws Exception {
        CountDownLatch entered = blockEngine();
        String id = submit("1. e4 *");
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        awaitTerminal(id, "TIMED_OUT");
        mvc.perform(get("/api/reviews/jobs/" + id + "/result"))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("JOB_TIMEOUT"));
    }

    @Test
    void shouldReturn404ForUnknownOrMalformedIdentifiers() throws Exception {
        for (String suffix : List.of("", "/result")) {
            mvc.perform(get("/api/reviews/jobs/not-a-job" + suffix))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("JOB_NOT_FOUND"));
        }
        mvc.perform(delete("/api/reviews/jobs/not-a-job"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("JOB_NOT_FOUND"));
    }

    private CountDownLatch blockEngine() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        when(engine.evaluate(anyString(), anyInt())).thenAnswer(invocation -> {
            entered.countDown(); release.await();
            return new StockfishEvaluationResponse("e2e4", 0, null, 12);
        });
        return entered;
    }

    private String submit(String pgn) throws Exception {
        String response = mvc.perform(post("/api/reviews/jobs").contentType(MediaType.APPLICATION_JSON).content(body(pgn)))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", startsWith("/api/reviews/jobs/")))
                .andExpect(jsonPath("$.state").value("QUEUED"))
                .andReturn().getResponse().getContentAsString();
        String id = mapper.readTree(response).get("id").asString();
        ids.add(id);
        return id;
    }

    private String body(String pgn) {
        return mapper.writeValueAsString(new GameReviewRequest(pgn, 12));
    }

    private void awaitTerminal(String id, String expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (true) {
            String body = mvc.perform(get("/api/reviews/jobs/" + id)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String state = mapper.readTree(body).get("state").asString();
            if (!state.equals("QUEUED") && !state.equals("RUNNING")) { assertEquals(expected, state); return; }
            if (System.nanoTime() > deadline) fail("Job did not finish");
            TimeUnit.MILLISECONDS.sleep(5);
        }
    }
}
