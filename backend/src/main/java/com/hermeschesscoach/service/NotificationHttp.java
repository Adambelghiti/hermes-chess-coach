package com.hermeschesscoach.service;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Small, bounded POST helper shared by the notification channels. */
final class NotificationHttp {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private NotificationHttp() {}

    static String json(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    static void post(URI endpoint, String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<Void> response =
                CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Notification endpoint returned HTTP " + response.statusCode());
        }
    }

    /** Validates an environment-provided webhook URL and rejects credentials/other schemes. */
    static URI webhook(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException malformed) {
            throw new IllegalArgumentException(label + " is invalid", malformed);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IllegalArgumentException(label + " must use http or https");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException(label + " must contain a host");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException(label + " must not contain credentials");
        }
        return uri;
    }
}
