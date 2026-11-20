package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ReviewErrorResponse;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.SocketTimeoutException;

public final class ReviewErrors {
    private ReviewErrors() {}

    public static ReviewErrorResponse from(Throwable exception) {
        if (exception instanceof ReviewJobException job) return job.error();
        if (exception instanceof InvalidPgnException)
            return new ReviewErrorResponse(400, "INVALID_PGN", "PGN is malformed or contains illegal moves");
        if (exception instanceof ResponseStatusException)
            return new ReviewErrorResponse(400, "INVALID_REQUEST", "Invalid review request");
        if (exception instanceof EngineTimeoutException || exception instanceof SocketTimeoutException)
            return new ReviewErrorResponse(504, "ENGINE_TIMEOUT", "Chess engine operation timed out");
        if (exception instanceof IOException || exception instanceof InterruptedException)
            return new ReviewErrorResponse(503, "ENGINE_UNAVAILABLE", "Chess engine is unavailable");
        return new ReviewErrorResponse(500, "INTERNAL_ERROR", "Unable to review game");
    }
}
