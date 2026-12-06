package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachAccountInfo;
import com.hermeschesscoach.dto.CoachAccountsResponse;
import com.hermeschesscoach.dto.CoachBrilliant;
import com.hermeschesscoach.dto.CoachCompareResponse;
import com.hermeschesscoach.dto.CoachFollowUpRequest;
import com.hermeschesscoach.dto.CoachFollowUpResponse;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.dto.CoachStatusResponse;
import com.hermeschesscoach.dto.CoachTrainingCompleteRequest;
import com.hermeschesscoach.dto.CoachTrainingPlan;
import com.hermeschesscoach.dto.PracticeGameRequest;
import com.hermeschesscoach.dto.PracticeGameResponse;
import com.hermeschesscoach.dto.PracticeMoveRequest;
import com.hermeschesscoach.dto.PuzzleAttemptRequest;
import com.hermeschesscoach.dto.ReviewErrorResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.service.CoachAccountService;
import com.hermeschesscoach.service.CoachDemoReadOnlyException;
import com.hermeschesscoach.service.CoachDemoService;
import com.hermeschesscoach.service.CoachIngestionService;
import com.hermeschesscoach.service.CoachInsightsService;
import com.hermeschesscoach.service.CoachNarrativeService;
import com.hermeschesscoach.service.CoachOwner;
import com.hermeschesscoach.service.CoachPuzzleService;
import com.hermeschesscoach.service.CoachReportCache;
import com.hermeschesscoach.service.CoachStore;
import com.hermeschesscoach.service.CoachTrainingService;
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
import java.security.Principal;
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
    private final CoachReportCache cache;
    private final CoachDemoService demo;
    private final CoachTrainingService training;

    public CoachController(
            @Value("${stockfish.path:}") String stockfishPath,
            CoachAccountService accounts,
            CoachStore store,
            CoachInsightsService insights,
            CoachNarrativeService narrative,
            CoachIngestionService ingestion,
            PracticeGameService practice,
            CoachPuzzleService puzzles,
            CoachReportCache cache,
            CoachDemoService demo,
            CoachTrainingService training) {
        this.engineConfigured = isEngineConfigured(stockfishPath);
        this.accounts = accounts;
        this.store = store;
        this.insights = insights;
        this.narrative = narrative;
        this.ingestion = ingestion;
        this.practice = practice;
        this.puzzles = puzzles;
        this.cache = cache;
        this.demo = demo;
        this.training = training;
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
    public CoachAccountsResponse getAccounts(Principal principal) {
        String owner = CoachOwner.of(principal);
        CoachDataset dataset = store.load(owner);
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
        return demo.accounts(new CoachAccountsResponse(
                accounts.configured(), summaries, ingestion.status(owner)));
    }

    @PostMapping("/refresh")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CoachRefreshStatus refresh(Principal principal) {
        demo.requireWritable("Refresh");
        cache.invalidate();
        return ingestion.start(CoachOwner.of(principal));
    }

    @GetMapping("/refresh")
    public CoachRefreshStatus refreshStatus(Principal principal) {
        return demo.refresh(ingestion.status(CoachOwner.of(principal)));
    }

    @GetMapping("/insights")
    public CoachInsightsResponse getInsights(
            Principal principal,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "30") int trendDays) {
        String owner = CoachOwner.of(principal);
        CoachDataset dataset = store.load(owner);
        CoachInsightsResponse report = cache.insights(owner, dataset,
                date == null ? null : date.toString(), minRating, maxRating, trendDays,
                () -> insights.build(dataset, accounts.accounts(), minRating, maxRating, date,
                        trendDays));
        return demo.insights(report);
    }

    @GetMapping("/brilliants")
    public List<CoachBrilliant> getBrilliants(
            Principal principal,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false) Integer limit) {
        return demo.brilliants(
                insights.brilliants(store.load(CoachOwner.of(principal)), minRating, maxRating,
                        limit));
    }

    @GetMapping("/compare")
    public CoachCompareResponse compare(
            Principal principal,
            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(defaultValue = "30") int trendDays) {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("from must not be after to");
        }
        String owner = CoachOwner.of(principal);
        CoachDataset dataset = store.load(owner);
        return demo.compare(new CoachCompareResponse(
                from.toString(),
                to.toString(),
                cache.insights(owner, dataset, from.toString(), minRating, maxRating, trendDays,
                        () -> insights.build(dataset, accounts.accounts(), minRating, maxRating,
                                from, trendDays)),
                cache.insights(owner, dataset, to.toString(), minRating, maxRating, trendDays,
                        () -> insights.build(dataset, accounts.accounts(), minRating, maxRating,
                                to, trendDays))));
    }

    @GetMapping("/training")
    public CoachTrainingPlan getTraining(
            Principal principal,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating) {
        return training.plan(CoachOwner.of(principal), date, minRating, maxRating);
    }

    @PostMapping("/training/complete")
    public CoachTrainingPlan completeTraining(
            Principal principal,
            @RequestBody(required = false) CoachTrainingCompleteRequest request) {
        demo.requireWritable("Training");
        if (request == null || request.drillId() == null || request.drillId().isBlank()) {
            throw new IllegalArgumentException("drillId is required");
        }
        LocalDate date = request.date() == null ? null : LocalDate.parse(request.date());
        return training.complete(CoachOwner.of(principal), date, request.drillId(),
                request.minRating(), request.maxRating());
    }

    @GetMapping("/narrative")
    public ResponseEntity<CoachNarrativeResponse> getNarrative(
            Principal principal,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        String owner = CoachOwner.of(principal);
        CoachDataset dataset = store.load(owner);
        String day = date == null ? null : date.toString();
        CoachInsightsResponse report = cache.insights(owner, dataset, day, minRating, maxRating,
                30,
                () -> insights.build(dataset, accounts.accounts(), minRating, maxRating, date));
        CoachNarrativeResponse body = cache.narrative(owner, dataset, day, minRating, maxRating,
                () -> narrative.narrate(report));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(body);
    }

    @PostMapping("/narrative/follow-up")
    public ResponseEntity<CoachFollowUpResponse> followUp(
            Principal principal,
            @RequestBody(required = false) CoachFollowUpRequest request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new IllegalArgumentException("question is required");
        }
        String owner = CoachOwner.of(principal);
        LocalDate date = request.date() == null ? null : LocalDate.parse(request.date());
        CoachDataset dataset = store.load(owner);
        String day = date == null ? null : date.toString();
        CoachInsightsResponse report = cache.insights(owner, dataset, day, request.minRating(),
                request.maxRating(), 30,
                () -> insights.build(dataset, accounts.accounts(), request.minRating(),
                        request.maxRating(), date));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(narrative.followUp(report, request.question()));
    }

    @PostMapping("/practice/games")
    @ResponseStatus(HttpStatus.CREATED)
    public PracticeGameResponse startPractice(
            Principal principal,
            @RequestBody(required = false) PracticeGameRequest request) {
        demo.requireWritable("Practice");
        return practice.start(CoachOwner.of(principal),
                request == null ? null : request.rating(),
                request == null ? null : request.color());
    }

    @GetMapping("/puzzles")
    public CoachPuzzlesResponse getPuzzles(
            Principal principal,
            @RequestParam(defaultValue = "true") boolean dueOnly,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return demo.puzzles(puzzles.list(CoachOwner.of(principal), dueOnly, limit, minRating,
                maxRating, date));
    }

    @PostMapping("/puzzles/{id}/attempt")
    public CoachPuzzleAttemptResponse attemptPuzzle(
            Principal principal,
            @PathVariable String id,
            @RequestBody(required = false) PuzzleAttemptRequest request) {
        demo.requireWritable("Puzzle attempts");
        return demo.attempt(puzzles.attempt(CoachOwner.of(principal), id,
                request == null ? null : request.uci()));
    }

    @GetMapping("/practice/games/{id}")
    public PracticeGameResponse getPractice(Principal principal, @PathVariable String id) {
        return practice.get(CoachOwner.of(principal), id);
    }

    @PostMapping("/practice/games/{id}/moves")
    public PracticeGameResponse playPractice(
            Principal principal,
            @PathVariable String id,
            @RequestBody(required = false) PracticeMoveRequest request) {
        demo.requireWritable("Practice");
        return practice.play(CoachOwner.of(principal), id,
                request == null ? null : request.uci());
    }

    @PostMapping("/practice/games/{id}/resign")
    public PracticeGameResponse resignPractice(Principal principal, @PathVariable String id) {
        demo.requireWritable("Practice");
        return practice.resign(CoachOwner.of(principal), id);
    }

    @DeleteMapping("/practice/games/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePractice(Principal principal, @PathVariable String id) {
        demo.requireWritable("Practice");
        // Practise games are short-lived; explicit deletion is intentionally a no-op
        // beyond validating that the client is looking at a real game.
        practice.get(CoachOwner.of(principal), id);
    }

    @ExceptionHandler(CoachDemoReadOnlyException.class)
    public ResponseEntity<ReviewErrorResponse> demoReadOnly(
            CoachDemoReadOnlyException exception) {
        return error(HttpStatus.FORBIDDEN, "DEMO_READ_ONLY",
                "The public demo is read-only");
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
