package com.hermeschesscoach.service;

/** Minimal boundary so the narrative service can be tested without a network. */
public interface CoachAiClient {

    boolean enabled();

    /**
     * Returns the model's text, or {@code null} when the model is disabled,
     * unreachable or returns an unusable response. Implementations must not
     * throw for a normal network failure; the caller always has a fallback.
     */
    String generate(String systemPrompt, String userPrompt);
}
