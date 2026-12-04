package com.hermeschesscoach.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Calls a local Ollama server's {@code POST /api/generate} endpoint with
 * streaming disabled. The base URL is environment-only; it is never accepted
 * from an HTTP request, which keeps this integration out of SSRF reach.
 */
@Service
public class OllamaCoachAiClient implements CoachAiClient {

    private static final Logger LOG = LoggerFactory.getLogger(OllamaCoachAiClient.class);
    private static final int MAX_NARRATIVE_CHARS = 1200;

    private final boolean enabled;
    private final URI endpoint;
    private final String model;
    private final Duration timeout;
    private final HttpClient http;
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Autowired
    public OllamaCoachAiClient(
            @Value("${coach.ai.enabled:false}") boolean enabled,
            @Value("${coach.ai.url:http://localhost:11434}") String baseUrl,
            @Value("${coach.ai.model:llama3.2}") String model,
            @Value("${coach.ai.timeout-seconds:25}") int timeoutSeconds) {
        this(enabled, baseUrl, model, Duration.ofSeconds(validateTimeout(timeoutSeconds)));
    }

    OllamaCoachAiClient(boolean enabled, String baseUrl, String model, Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()
                || timeout.toSeconds() > 120) {
            throw new IllegalArgumentException("Coach AI timeout must be 1–120 seconds");
        }
        if (model == null || model.isBlank() || !model.matches("[A-Za-z0-9._:/-]{1,80}")) {
            throw new IllegalArgumentException("Coach AI model name is invalid");
        }
        this.enabled = enabled;
        this.model = model;
        this.timeout = timeout;
        this.endpoint = enabled ? endpoint(baseUrl) : null;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(10, timeout.toSeconds())))
                .build();
    }

    private static int validateTimeout(int timeoutSeconds) {
        if (timeoutSeconds < 1 || timeoutSeconds > 120) {
            throw new IllegalArgumentException("Coach AI timeout must be 1–120 seconds");
        }
        return timeoutSeconds;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public String generate(String systemPrompt, String userPrompt) {
        if (!enabled) {
            return null;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("prompt", userPrompt);
            body.put("system", systemPrompt);
            body.put("stream", false);
            body.put("options", Map.of("temperature", 0.3, "num_predict", 180));

            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                LOG.warn("Coach AI returned HTTP {}; using the rule-based fallback",
                        response.statusCode());
                return null;
            }

            Map<?, ?> parsed = mapper.readValue(response.body(), Map.class);
            Object text = parsed.get("response");
            if (text == null || text.toString().isBlank()) {
                return null;
            }
            String trimmed = text.toString().trim();
            return trimmed.length() <= MAX_NARRATIVE_CHARS
                    ? trimmed
                    : trimmed.substring(0, MAX_NARRATIVE_CHARS).trim();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception failure) {
            // A local model being down must never break the insights page.
            LOG.warn("Coach AI call failed ({}); using the rule-based fallback",
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    private URI endpoint(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("Coach AI URL must not be blank");
        }
        String value = baseUrl.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalArgumentException("Coach AI URL is invalid", malformed);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IllegalArgumentException("Coach AI URL must use http or https");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("Coach AI URL must contain a host");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Coach AI URL must not contain credentials");
        }
        return URI.create(value + "/api/generate");
    }
}
