package com.hermeschesscoach.controller;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.junit.jupiter.api.Test;
import java.util.concurrent.*;
import jakarta.servlet.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.security.test.context.support.WithMockUser("alice")
class ReviewBodyLimitTest extends com.hermeschesscoach.AuthenticatedBackendTest {
    @Autowired MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {"/api/reviews/analyze", "/api/reviews/jobs"})
    void rejectsRawJsonBeforeDeserializationEvenWithSmallPgn(String endpoint) throws Exception {
        mvc.perform(post(endpoint).contentType("application/json")
                        .content("{\"pgn\":\"*\",\"padding\":\"" + "x".repeat(65536) + "\"}"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("REVIEW_BODY_TOO_LARGE"))
                .andExpect(jsonPath("$.status").value(413));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/reviews/analyze;jsessionid=abc", "/api/reviews/./analyze"})
    void rejectsAmbiguousPathsBeforeReadingTheBody(String path) throws Exception {
        mvc.perform(post(path).contentType("application/json")
                        .content("{\"pgn\":\"*\",\"padding\":\"" + "x".repeat(65536) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void enforcesLimitOnPercentEncodedReviewPaths() throws Exception {
        for (String path : new String[]{"/api/reviews/%61nalyze", "/api/reviews/%6Aobs"}) {
            ReviewBodyLimitFilter filter = new ReviewBodyLimitFilter(32, 1);
            MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
            request.setContent(new byte[33]);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> fail("Encoded review path must not enter MVC"));
            assertEquals(413, response.getStatus(), path);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {31, 32, 33})
    void countsUnknownLengthBodiesAndAllowsExactByteBoundary(int bytes) throws Exception {
        ReviewBodyLimitFilter filter = new ReviewBodyLimitFilter(32, 1);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/reviews/analyze") {
            @Override public long getContentLengthLong() { return -1; }
        };
        request.setContent(new byte[bytes]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            assertEquals(bytes, req.getInputStream().readAllBytes().length);
            res.getWriter().write("accepted");
        });
        assertEquals(bytes > 32 ? 413 : 200, response.getStatus());
        if (bytes <= 32) assertEquals("accepted", response.getContentAsString());
    }

    @Test
    void saturatedBodyReadersRejectWithoutWaitingAndReleasePermits() throws Exception {
        ReviewBodyLimitFilter filter = new ReviewBodyLimitFilter(32, 1);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        MockHttpServletRequest slow = new MockHttpServletRequest("POST", "/api/reviews/analyze") {
            @Override public ServletInputStream getInputStream() {
                return new ServletInputStream() {
                    @Override public int read() throws IOException {
                        entered.countDown();
                        try { if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("test gate timed out"); }
                        catch (InterruptedException error) { throw new IOException(error); }
                        return -1;
                    }
                    @Override public boolean isReady() { return true; }
                    @Override public boolean isFinished() { return false; }
                    @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
                };
            }
        };
        try (ExecutorService caller = Executors.newSingleThreadExecutor()) {
            Future<?> reading = caller.submit(() -> {
                filter.doFilter(slow, new MockHttpServletResponse(), (req, res) -> {});
                return null;
            });
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            MockHttpServletResponse rejected = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("POST", "/api/reviews/jobs"), rejected,
                    (req, res) -> fail("Saturated reader must not enter MVC"));
            assertEquals(503, rejected.getStatus());
            release.countDown();
            reading.get(2, TimeUnit.SECONDS);
            MockHttpServletResponse recovered = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("POST", "/api/reviews/jobs"), recovered,
                    (req, res) -> res.getWriter().write("recovered"));
            assertEquals("recovered", recovered.getContentAsString());
        } finally { release.countDown(); }
    }
}
