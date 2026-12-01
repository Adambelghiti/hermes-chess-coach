package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.GameReviewRequest;
import com.hermeschesscoach.dto.SacrificeCandidate;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.service.SacrificeDetectionService;
import com.hermeschesscoach.service.StockfishService;
import com.hermeschesscoach.service.EngineTimeoutException;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.security.test.context.support.WithMockUser("alice")
class GameReviewHttpIntegrationTest extends com.hermeschesscoach.AuthenticatedBackendTest {

    private static final String PGN = """
            [Event "HTTP regression"]
            [White "Alice"]
            [Black "Bob"]
            [Result "*"]

            1. e4 {[%clk 0:05:00]} e5 2. Nf3 Nc6 *
            """;
    private static final String INTERNAL = "D:/private/engine/stockfish.exe secret diagnostic";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private StockfishService engine;

    @MockitoBean
    private SacrificeDetectionService sacrifices;

    private final JsonMapper mapper = new JsonMapper();

    @BeforeEach
    void setUpEngine() throws Exception {
        when(engine.evaluate(anyString(), anyInt()))
                .thenReturn(new StockfishEvaluationResponse("e2e4", 0, null, 12));
        when(sacrifices.detectSacrifices(any())).thenReturn(List.of());
    }

    @Test
    void shouldPreserveSuccessfulReviewAndBothStatisticsObjects() throws Exception {
        review(PGN, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(4))
                .andExpect(jsonPath("$.positions", hasSize(5)))
                .andExpect(jsonPath("$.moves", hasSize(4)))
                .andExpect(jsonPath("$.moves[0].move.san").value("e4"))
                .andExpect(jsonPath("$.statistics.white.playerName").value("Alice"))
                .andExpect(jsonPath("$.statistics.black.playerName").value("Bob"))
                .andExpect(jsonPath("$.statistics.white.moveCount").value(2))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(2));
        verify(engine, times(5)).evaluate(anyString(), eq(12));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{}", "{\"depth\":12}", "{\"pgn\":null}", "{\"pgn\":\"  \"}",
            "{", "[]", "{\"pgn\":{}}", "{\"pgn\":\"*\",\"depth\":{}}",
            "{\"pgn\":\"*\",\"depth\":true}", "{\"pgn\":\"*\",\"depth\":12.5}",
            "{\"pgn\":\"*\",\"depth\":99999999999999999999}", "{\"pgn\":123}",
            "{\"pgn\":\"*\"} garbage", "{\"pgn\":\"*\",\"depth\":\"12\"}"})
    void shouldRejectInvalidRequestBodiesWithoutEngineWork(String body) throws Exception {
        expectError(mvc.perform(post("/api/reviews/analyze")
                        .contentType(MediaType.APPLICATION_JSON).content(body)),
                400, "INVALID_REQUEST", "Invalid review request");
        verifyNoInteractions(engine);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 7, 17, Integer.MAX_VALUE})
    void shouldRejectDepthOutsideExistingLimits(int depth) throws Exception {
        expectError(review(PGN, depth), 400, "INVALID_REQUEST", "Invalid review request");
        verifyNoInteractions(engine);
    }

    @Test
    void shouldRejectOversizedPgnBeforeParsingOrEngineWork() throws Exception {
        expectError(review("x".repeat(10_001), 12), 400, "INVALID_REQUEST", "Invalid review request");
        verifyNoInteractions(engine);
    }

    @Test
    void shouldSafelyValidateLongTagValueWithinInputLimit() throws Exception {
        review("[Event \"" + "a".repeat(9_000) + "\"]\n*", 12)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(0));
        verifyNoInteractions(engine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not a PGN", "1. e4 e5 2. Bh6 *", "1. e4 {unclosed comment *",
            "[White \"Alice\"\n1. e4 *", "1. e4 (1. d4 *", "1. e4 *\nthis is not another game",
            "[FEN \"not a fen\"]\n*", "[FEN \"8/8/8/8/8/8/8/8 w - - 0 1\"]\n*",
            "1. e5 *", "1. e4 e4 *", "1... e5 *", "1... e4 *"})
    void shouldRejectMalformedPgnUsingRealParser(String pgn) throws Exception {
        expectError(review(pgn, 12), 400, "INVALID_PGN", "PGN is malformed or contains illegal moves");
        verifyNoInteractions(engine);
    }

    @Test
    void shouldRejectUnsupportedMediaTypeAs415() throws Exception {
        mvc.perform(post("/api/reviews/analyze")
                        .contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.message").value("Content type must be application/json"))
                .andExpect(jsonPath("$.*", hasSize(3)));
        verifyNoInteractions(engine);
    }

    @Test
    void shouldReviewMoveTextWithoutResultRatherThanSilentlyDroppingMoves() throws Exception {
        review("1. e4 e5", 8)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(2))
                .andExpect(jsonPath("$.statistics.white.moveCount").value(1))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(1));
    }

    @Test
    void shouldKeepEmptyGameCompatible() throws Exception {
        review("*", 16)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.white.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(0));
        verifyNoInteractions(engine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"w", "b"})
    void shouldPreserveEmptySetUpFenAndStatistics(String side) throws Exception {
        String fen = "7k/8/8/8/8/8/8/K7 " + side + " - - 7 10";
        String pgn = "[SetUp \"1\"]\n[FEN \"" + fen + "\"]\n*";

        review(pgn, 12)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(0))
                .andExpect(jsonPath("$.positions", hasSize(1)))
                .andExpect(jsonPath("$.positions[0]").value(fen))
                .andExpect(jsonPath("$.moves").isEmpty())
                .andExpect(jsonPath("$.statistics.white.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(0))
                .andExpect(jsonPath("$.statistics.white.averageCentipawnLoss").value(nullValue()))
                .andExpect(jsonPath("$.statistics.black.averageExpectedPointsLoss").value(nullValue()));
        verifyNoInteractions(engine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"w", "b"})
    void shouldPreserveNonemptySetUpFenSideAndMoveNumbers(String side) throws Exception {
        String fen = "7k/8/8/8/8/8/8/K7 " + side + " - - 7 10";
        boolean blackFirst = side.equals("b");
        String afterFirst = blackFirst ? "8/7k/8/8/8/8/8/K7 w - - 8 11" : "7k/8/8/8/8/8/1K6/8 b - - 8 10";
        String afterLast = blackFirst ? "8/7k/8/8/8/8/1K6/8 b - - 9 11" : "8/7k/8/8/8/8/1K6/8 w - - 9 11";
        String pgn = "[SetUp \"1\"]\n[FEN \"" + fen + "\"]\n"
                + (blackFirst ? "10... Kh7 11. Kb2 *" : "10. Kb2 Kh7 *");

        review(pgn, 12)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(2))
                .andExpect(jsonPath("$.positions", hasSize(3)))
                .andExpect(jsonPath("$.positions[0]").value(fen))
                .andExpect(jsonPath("$.positions[1]").value(afterFirst))
                .andExpect(jsonPath("$.positions[2]").value(afterLast))
                .andExpect(jsonPath("$.moves[0].move.color").value(blackFirst ? "BLACK" : "WHITE"))
                .andExpect(jsonPath("$.moves[0].move.moveNumber").value(10))
                .andExpect(jsonPath("$.moves[1].move.moveNumber").value(blackFirst ? 11 : 10))
                .andExpect(jsonPath("$.statistics.white.moveCount").value(1))
                .andExpect(jsonPath("$.statistics.black.moveCount").value(1));
        verify(engine).evaluate(fen, 12);
        verify(engine).evaluate(afterFirst, 12);
        verify(engine).evaluate(afterLast, 12);
    }

    @Test
    void shouldRejectExcessivelyNestedVariationsBeforeEngineWork() throws Exception {
        expectError(review("1. e4 " + "(1. d4 ".repeat(100) + ")".repeat(100) + " *", 12),
                400, "INVALID_PGN", "PGN is malformed or contains illegal moves");
        verifyNoInteractions(engine);
    }

    @Test
    void shouldAcceptAnnotatedPgnWithBomAndBalancedVariations() throws Exception {
        review("\uFEFF[Event \"Annotated {game}\"]\n1. e4 (1. d4 d5) e5 ; comment\n2. Nf3 * {done}", 12)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moveCount").value(3));
    }

    @Test
    void shouldReturnSanitizedUnavailableResponseForEngineIoFailure() throws Exception {
        when(engine.evaluate(anyString(), anyInt())).thenThrow(new IOException(INTERNAL));
        expectError(review(PGN, 12), 503, "ENGINE_UNAVAILABLE", "Chess engine is unavailable");
    }

    @Test
    void shouldReturnSanitizedTimeoutResponseForEngineTimeout() throws Exception {
        when(engine.evaluate(anyString(), anyInt())).thenThrow(new EngineTimeoutException(new IOException(INTERNAL)));
        expectError(review(PGN, 12), 504, "ENGINE_TIMEOUT", "Chess engine operation timed out");
    }

    @Test
    void shouldHandleFailureDuringAdvancedMultiPvAnalysis() throws Exception {
        when(sacrifices.detectSacrifices(any())).thenReturn(List.of(
                new SacrificeCandidate("e4", "PAWN", 300, 0, 300, 300, true)));
        when(engine.evaluateMultiPv(anyString(), anyInt(), eq(3))).thenThrow(new IOException(INTERNAL));
        expectError(review(PGN, 12), 503, "ENGINE_UNAVAILABLE", "Chess engine is unavailable");
        verify(engine).evaluateMultiPv(anyString(), eq(12), eq(3));
    }

    @Test
    void shouldHandleTimeoutDuringAdvancedMultiPvAnalysis() throws Exception {
        when(sacrifices.detectSacrifices(any())).thenReturn(List.of(
                new SacrificeCandidate("e4", "PAWN", 300, 0, 300, 300, true)));
        when(engine.evaluateMultiPv(anyString(), anyInt(), eq(3)))
                .thenThrow(new EngineTimeoutException(new IOException(INTERNAL)));
        expectError(review(PGN, 12), 504, "ENGINE_TIMEOUT", "Chess engine operation timed out");
    }

    @Test
    void shouldRestoreInterruptAndReturnUnavailableInsteadOfLeakingDetails() throws Exception {
        when(engine.evaluate(anyString(), anyInt())).thenThrow(new InterruptedException(INTERNAL));
        try {
            expectError(review(PGN, 12), 503, "ENGINE_UNAVAILABLE", "Chess engine is unavailable");
            assertFalse(Thread.currentThread().isInterrupted(), "Worker interruption must not contaminate servlet threads");
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldNotMisclassifyUnexpectedServerBugsAsInvalidPgn() throws Exception {
        when(engine.evaluate(anyString(), anyInt())).thenThrow(new IllegalStateException(INTERNAL));
        expectError(review(PGN, 12), 500, "INTERNAL_ERROR", "Unable to review game");
    }

    private ResultActions review(String pgn, Integer depth) throws Exception {
        ResultActions initial = mvc.perform(post("/api/reviews/analyze").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new GameReviewRequest(pgn, depth))));
        if (initial.andReturn().getRequest().isAsyncStarted()) {
            initial.andReturn().getAsyncResult(5000);
            return mvc.perform(asyncDispatch(initial.andReturn()));
        }
        return initial;
    }

    private void expectError(ResultActions result, int status, String code, String message) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.*", hasSize(3)))
                .andExpect(content().string(not(containsString(INTERNAL))))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }
}
