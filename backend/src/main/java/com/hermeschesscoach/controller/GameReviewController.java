package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.GameReviewRequest;
import com.hermeschesscoach.service.ReviewJobService;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

@RestController
@RequestMapping("/api/reviews")
public class GameReviewController {

    private final ReviewJobService gameReviewService;

    public GameReviewController(
            ReviewJobService gameReviewService) {

        this.gameReviewService = gameReviewService;
    }

    @PostMapping("/analyze")
    public DeferredResult<GameAnalysisResponse> analyzeGame(
            @RequestBody(required = false) GameReviewRequest request, HttpServletRequest http)
            throws Exception {

        Long started = http == null ? null : (Long) http.getAttribute(ReviewBodyLimitFilter.STARTED_NANOS);
        return gameReviewService.analyze(request, started == null ? System.nanoTime() : started);
    }
}
