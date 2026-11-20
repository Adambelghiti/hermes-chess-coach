package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.GameReviewRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class ReviewRequestValidation {
    private ReviewRequestValidation() {}

    public static int depth(GameReviewRequest request) {
        if (request == null || request.pgn() == null || request.pgn().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PGN is required");
        }
        if (request.pgn().length() > 10_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PGN exceeds the maximum length");
        }
        int depth = request.depth() == null ? 12 : request.depth();
        if (depth < 8 || depth > 16) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Depth must be between 8 and 16");
        }
        return depth;
    }
}
