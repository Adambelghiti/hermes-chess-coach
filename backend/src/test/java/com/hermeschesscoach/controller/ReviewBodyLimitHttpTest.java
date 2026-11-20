package com.hermeschesscoach.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the real Tomcat connector: encoded paths are decoded by the servlet
 * container and by Spring MVC routing, so the body cap must be applied to the
 * decoded path rather than only to the raw request URI.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReviewBodyLimitHttpTest extends com.hermeschesscoach.AuthenticatedBackendTest {
    private static final String OVERSIZED =
            "{\"pgn\":\"*\",\"padding\":\"" + "x".repeat(65536) + "\"}";

    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newHttpClient();

    @ParameterizedTest
    @ValueSource(strings = {"/api/reviews/analyze", "/api/reviews/%61nalyze",
            "/api/reviews/jobs", "/api/reviews/%6Aobs"})
    void rawBodyCapCannotBeBypassedWithEncodedPath(String path) throws Exception {
        HttpResponse<String> response = post(path, OVERSIZED);
        assertEquals(413, response.statusCode(), path);
        assertTrue(response.body().contains("REVIEW_BODY_TOO_LARGE"), response.body());
    }

    @Test
    void chunkedOversizedBodyIsRejectedOnEncodedPath() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri("/api/reviews/%61nalyze"))
                .header("Authorization", bearer("alice"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(
                        () -> new ByteArrayInputStream(OVERSIZED.getBytes(StandardCharsets.UTF_8))))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(413, response.statusCode());
        assertTrue(response.body().contains("REVIEW_BODY_TOO_LARGE"), response.body());
    }

    @Test
    void encodedReviewPathStillReachesTheHandlerWithinTheLimit() throws Exception {
        HttpResponse<String> response = post("/api/reviews/%61nalyze", "{\"pgn\":\"*\"}");
        assertEquals(200, response.statusCode(), response.body());
        assertTrue(response.body().contains("\"moveCount\":0"), response.body());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path))
                .header("Authorization", bearer("alice"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
