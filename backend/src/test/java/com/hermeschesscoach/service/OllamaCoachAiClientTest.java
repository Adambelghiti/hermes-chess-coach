package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OllamaCoachAiClientTest {

    @Test
    void shouldOnlyAcceptHttpAndHttpsEndpointsWhenEnabled() {
        assertThrows(IllegalArgumentException.class,
                () -> new OllamaCoachAiClient(true, "file:///etc/passwd", "llama3.2",
                        Duration.ofSeconds(5)));
        assertThrows(IllegalArgumentException.class,
                () -> new OllamaCoachAiClient(true, "ftp://localhost:11434", "llama3.2",
                        Duration.ofSeconds(5)));
        assertThrows(IllegalArgumentException.class,
                () -> new OllamaCoachAiClient(true, "not-a-url", "llama3.2",
                        Duration.ofSeconds(5)));
    }

    @Test
    void shouldStayInactiveWhenDisabledEvenWithAnInvalidUrl() {
        OllamaCoachAiClient client = new OllamaCoachAiClient(
                false, "not-a-url", "llama3.2", Duration.ofSeconds(5));

        assertFalse(client.enabled());
        assertNull(client.generate("system", "prompt"));
    }
}
