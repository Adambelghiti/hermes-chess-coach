package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.GameReviewRequest;
import com.hermeschesscoach.service.GameReviewService;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/reviews")
public class GameReviewController {

    private static final int DEFAULT_DEPTH = 12;
    private static final int MIN_DEPTH = 8;
    private static final int MAX_DEPTH = 16;
    private static final int MAX_PGN_LENGTH = 10_000;

    private final GameReviewService gameReviewService;

    public GameReviewController(
            GameReviewService gameReviewService) {

        this.gameReviewService = gameReviewService;
    }

    @PostMapping("/analyze")
    public GameAnalysisResponse analyzeGame(
            @RequestBody(required = false) GameReviewRequest request)
            throws Exception {

        if (request == null
                || request.pgn() == null
                || request.pgn().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PGN is required"
            );
        }

        if (request.pgn().length() > MAX_PGN_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PGN exceeds the maximum length"
            );
        }

        int depth = request.depth() == null
                ? DEFAULT_DEPTH
                : request.depth();

        if (depth < MIN_DEPTH || depth > MAX_DEPTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Depth must be between 8 and 16"
            );
        }

        return gameReviewService.analyzeGame(
                request.pgn(),
                depth
        );
    }
}