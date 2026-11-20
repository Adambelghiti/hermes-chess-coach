package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.GameReviewRequest;
import com.hermeschesscoach.dto.ReviewJobResponse;
import com.hermeschesscoach.service.ReviewJobService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;

@RestController
@RequestMapping("/api/reviews/jobs")
public class ReviewJobController {
    private final ReviewJobService jobs;

    public ReviewJobController(ReviewJobService jobs) {
        this.jobs = jobs;
    }

    @PostMapping
    public ResponseEntity<ReviewJobResponse> submit(@RequestBody(required = false) GameReviewRequest request, HttpServletRequest http) {
        Long started = (Long) http.getAttribute(ReviewBodyLimitFilter.STARTED_NANOS);
        ReviewJobResponse job = jobs.submit(request, started == null ? System.nanoTime() : started);
        return ResponseEntity.accepted().location(URI.create("/api/reviews/jobs/" + job.id()))
                .cacheControl(CacheControl.noStore()).body(job);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReviewJobResponse> status(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.status(id));
    }

    @GetMapping("/{id}/result")
    public ResponseEntity<GameAnalysisResponse> result(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.result(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ReviewJobResponse> cancel(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.cancel(id));
    }
}
