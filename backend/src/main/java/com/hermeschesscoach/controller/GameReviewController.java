package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.GameReviewRequest;
import com.hermeschesscoach.service.GameReviewService;
import com.hermeschesscoach.service.ReviewRequestValidation;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reviews")
public class GameReviewController {

    private final GameReviewService gameReviewService;

    public GameReviewController(
            GameReviewService gameReviewService) {

        this.gameReviewService = gameReviewService;
    }

    @PostMapping("/analyze")
    public GameAnalysisResponse analyzeGame(
            @RequestBody(required = false) GameReviewRequest request)
            throws Exception {

        int depth = ReviewRequestValidation.depth(request);

        return gameReviewService.analyzeGame(
                request.pgn(),
                depth
        );
    }
}
