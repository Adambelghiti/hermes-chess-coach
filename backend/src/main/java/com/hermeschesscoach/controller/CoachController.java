package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachAccountInfo;
import com.hermeschesscoach.dto.CoachAccountsResponse;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.dto.CoachStatusResponse;
import com.hermeschesscoach.dto.PracticeGameRequest;
import com.hermeschesscoach.dto.PracticeGameResponse;
import com.hermeschesscoach.dto.PracticeMoveRequest;
import com.hermeschesscoach.dto.PuzzleAttemptRequest;
import com.hermeschesscoach.dto.ReviewErrorResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.service.CoachAccountService;
import com.hermeschesscoach.service.CoachIngestionService;
import com.hermeschesscoach.service.CoachInsightsService;
import com.hermeschesscoach.service.CoachNarrativeService;
import com.hermeschesscoach.service.CoachPuzzleService;
import com.hermeschesscoach.service.CoachStore;
import com.hermeschesscoach.service.CoachUnavailableException;
import com.hermeschesscoach.service.PracticeGameService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/coach")
public class CoachController {

    private final boolean engineConfigured;
    private final CoachAccountService accounts;
    private final CoachStore store;
    private final CoachInsightsService insights;
    private final CoachNarrativeService narrative;
    private final CoachIngestionService ingestion;
    private final PracticeGameService practice;
    private final CoachPuzzleService puzzles;

    public CoachController(
            @Value("${stockfish.path:}") String stockfishPath,
            CoachAccountService accounts,
            CoachStore store,
            CoachInsightsService insights,
            CoachNarrativeService narrative,
            CoachIngestionService ingestion,
            PracticeGameService practice,
            CoachPuzzleService puzzles) {
        this.engineConfigured = isEngineConfigured(stockfishPath);
        this.accounts = accounts;
        this.store = store;
        this.insights = insights;
        this.narrative = narrative;
        this.ingestion = ingestion;
        this.practice = practice;
        this.puzzles = puzzles;
    }

    @GetMapping("/status")
    public CoachStatusResponse getStatus() {
        // Static configuration hint only; real availability is /actuator/health/readiness.
        return new CoachStatusResponse(
                "Hermes Chess Coach",
                "READY",
                engineConfigured ? "CONFIGURED" : "NOT_CONFIGURED",
                "0.1.0"
        );
    }

    @GetMapping("/accounts")
    public CoachAccountsResponse getAccounts() {
        CoachDataset dataset = store.load();
        List<CoachAccountInfo> summaries = accounts.accounts().stream()
                .map(username -> {
                    int games = (int) dataset.games().stream()
                            .filter(game -> username.equalsIgnoreCase(game.account()))
                            .count();
                    int flagged = dataset.games().stream()
                            .filter(game -> username.equalsIgnoreCase(game.account()))
                            .mapToInt(game -> game.flaggedMoves().size())
                            .sum();
                    return new CoachAccountInfo(username, games, flagged);
                })
                .toList();
        return new CoachAccountsResponse(accounts.configured(), summaries, ingestion.status());
    }

    @PostMapping("/refresh")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CoachRefreshStatus refresh() {
        return ingestion.start();
    }

    @GetMapping("/refresh")
    public CoachRefreshStatus refreshStatus() {
        return ingestion.status();
    }

    @GetMapping("/insights")
    public CoachInsightsResponse getInsights(
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "30") int trendDays) {
        return insights.build(store.load(), accounts.accounts(), minRating, maxRating, date,
                trendDays);
    }

    @GetMapping("/narrative")
    public ResponseEntity<CoachNarrativeResponse> getNarrative(
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        CoachInsightsResponse report =
                insights.build(store.load(), accounts.accounts(), minRating, maxRating, date);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(narrative.narrate(report));
    }

    @PostMapping("/practice/games")
    @ResponseStatus(HttpStatus.CREATED)
    public PracticeGameResponse startPractice(
            @RequestBody(required = false) PracticeGameRequest request) {
        return practice.start(
                request == null ? null : request.rating(),
                request == null ? null : request.color());
    }

    @GetMapping("/puzzles")
    public CoachPuzzlesResponse getPuzzles(
            @RequestParam(defaultValue = "true") boolean dueOnly,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return puzzles.list(dueOnly, limit, minRating, maxRating, date);
    }

    @PostMapping("/puzzles/{id}/attempt")
    public CoachPuzzleAttemptResponse attemptPuzzle(
            @PathVariable String id,
            @RequestBody(required = false) PuzzleAttemptRequest request) {
        return puzzles.attempt(id, request == null ? null : request.uci());
    }

    @GetMapping("/practice/games/{id}")
    public PracticeGameResponse getPractice(@PathVariable String id) {
        return practice.get(id);
    }

    @PostMapping("/practice/games/{id}/moves")
    public PracticeGameResponse playPractice(
            @PathVariable String id,
            @RequestBody(required = false) PracticeMoveRequest request) {
        return practice.play(id, request == null ? null : request.uci());
    }

    @PostMapping("/practice/games/{id}/resign")
    public PracticeGameResponse resignPractice(@PathVariable String id) {
        return practice.resign(id);
    }

    @DeleteMapping("/practice/games/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePractice(@PathVariable String id) {
        // Practise games are short-lived; explicit deletion is intentionally a no-op
        // beyond validating that the client is looking at a real game.
        practice.get(id);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ReviewErrorResponse> invalidRequest(IllegalArgumentException exception) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid coach request");
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ReviewErrorResponse> notFound(NoSuchElementException exception) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "Coach resource not found");
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ReviewErrorResponse> conflict(IllegalStateException exception) {
        return error(HttpStatus.CONFLICT, "COACH_NOT_READY", "The coach is not ready");
    }

    @ExceptionHandler(CoachUnavailableException.class)
    public ResponseEntity<ReviewErrorResponse> engineUnavailable(CoachUnavailableException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "COACH_UNAVAILABLE", "The chess engine is unavailable");
    }

    private ResponseEntity<ReviewErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(new ReviewErrorResponse(status.value(), code, message));
    }

    /**
     * True only when the configured engine can actually be resolved: an absolute
     * or relative path that exists, or a bare command name found on PATH.
     * A non-blank property alone is not enough, or a missing binary would be
     * reported as configured while every review fails with ENGINE_UNAVAILABLE.
     */
    static boolean isEngineConfigured(String stockfishPath) {
        if (stockfishPath == null || stockfishPath.isBlank()) return false;

        Path candidate;
        try {
            candidate = Path.of(stockfishPath.trim());
        } catch (InvalidPathException invalid) {
            return false;
        }

        if (candidate.isAbsolute() || stockfishPath.contains("/") || stockfishPath.contains("\\")) {
            return Files.isRegularFile(candidate);
        }
        return onPath(candidate.toString());
    }

    private static boolean onPath(String executable) {
        String path = System.getenv("PATH");
        if (path == null || path.isBlank()) return false;

        List<String> names = executableNames(executable);
        for (String directory : path.split(File.pathSeparator)) {
            if (directory.isBlank()) continue;
            for (String name : names) {
                try {
                    if (Files.isRegularFile(Path.of(directory, name))) return true;
                } catch (InvalidPathException ignored) {
                    // Malformed PATH entry; keep looking.
                }
            }
        }
        return false;
    }

    private static List<String> executableNames(String executable) {
        String lower = executable.toLowerCase(Locale.ROOT);
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                || lower.endsWith(".exe") || lower.endsWith(".cmd") || lower.endsWith(".bat")) {
            return List.of(executable);
        }
        return List.of(executable, executable + ".exe", executable + ".cmd", executable + ".bat");
    }
}
