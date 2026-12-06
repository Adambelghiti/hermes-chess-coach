package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import com.hermeschesscoach.dto.CoachPuzzle;
import com.hermeschesscoach.dto.CoachPuzzleAttemptResponse;
import com.hermeschesscoach.dto.CoachPuzzlesResponse;
import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import com.hermeschesscoach.model.CoachPuzzleProgress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Builds puzzles from the player's own mistakes and blunders. The puzzle list
 * is engine-free; the engine is only consulted when a move is attempted, so
 * opening the tab stays fast and the answer is never leaked early.
 */
@Service
public class CoachPuzzleService {

    private static final Logger LOG = LoggerFactory.getLogger(CoachPuzzleService.class);
    private static final int MAX_LIMIT = 50;
    private static final int DEFAULT_LIMIT = 20;
    private static final int[] INTERVALS = {1, 3, 7, 14, 30, 60};
    private static final String UCI = "[a-h][1-8][a-h][1-8][qrbn]?";

    private final CoachStore datasetStore;
    private final CoachPuzzleStore progressStore;
    private final CoachEngine engine;
    private final int analysisDepth;
    private final Clock clock;
    private final ZoneId zone;

    @Autowired
    public CoachPuzzleService(
            CoachStore datasetStore,
            CoachPuzzleStore progressStore,
            CoachEngine engine,
            @Value("${coach.puzzles.analysis-depth:12}") int analysisDepth,
            @Value("${coach.time-zone:UTC}") String timeZone) {
        this(datasetStore, progressStore, engine, analysisDepth, Clock.systemUTC(),
                ZoneId.of(timeZone));
    }

    CoachPuzzleService(CoachStore datasetStore, CoachPuzzleStore progressStore,
            CoachEngine engine, int analysisDepth, Clock clock, ZoneId zone) {
        if (analysisDepth < 1 || analysisDepth > 20) {
            throw new IllegalArgumentException("Puzzle analysis depth must be 1–20");
        }
        this.datasetStore = datasetStore;
        this.progressStore = progressStore;
        this.engine = engine;
        this.analysisDepth = analysisDepth;
        this.clock = clock;
        this.zone = zone;
    }

    public synchronized CoachPuzzlesResponse list(boolean dueOnly, Integer requestedLimit,
            Integer minRating, Integer maxRating, LocalDate date) {
        return list(CoachOwner.DEFAULT, dueOnly, requestedLimit, minRating, maxRating, date);
    }

    public synchronized CoachPuzzlesResponse list(String owner, boolean dueOnly,
            Integer requestedLimit, Integer minRating, Integer maxRating, LocalDate date) {
        String normalizedOwner = CoachOwner.normalize(owner);
        if (minRating != null && maxRating != null && minRating > maxRating) {
            throw new IllegalArgumentException("minRating must not exceed maxRating");
        }
        int limit = requestedLimit == null ? DEFAULT_LIMIT : requestedLimit;
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("Puzzle limit must be between 1 and 50");
        }

        LocalDate today = LocalDate.now(clock.withZone(zone));
        Map<String, CoachPuzzleProgress> progress = progressStore.load(normalizedOwner);
        List<CoachPuzzle> matching = new ArrayList<>();
        for (CoachGameRecord game : datasetStore.load(normalizedOwner).games()) {
            if (!inRatingRange(game, minRating, maxRating) || !dateMatches(game, date)) {
                continue;
            }
            for (CoachFlaggedMove move : game.flaggedMoves()) {
                if (!isPuzzleMove(move)) {
                    continue;
                }
                matching.add(puzzle(game, move, progress.get(id(game, move)), today));
            }
        }

        int due = (int) matching.stream().filter(CoachPuzzle::due).count();
        List<CoachPuzzle> selected = matching.stream()
                .filter(puzzle -> !dueOnly || puzzle.due())
                .sorted(puzzleOrder())
                .limit(limit)
                .toList();
        return new CoachPuzzlesResponse(selected, due, matching.size());
    }

    public synchronized CoachPuzzleAttemptResponse attempt(String puzzleId, String rawUci) {
        return attempt(CoachOwner.DEFAULT, puzzleId, rawUci);
    }

    public synchronized CoachPuzzleAttemptResponse attempt(String owner, String puzzleId,
            String rawUci) {
        String normalizedOwner = CoachOwner.normalize(owner);
        if (puzzleId == null || puzzleId.isBlank() || puzzleId.length() > 128) {
            throw new NoSuchElementException("Puzzle not found");
        }
        String played = normalizeUci(rawUci);
        Candidate candidate = find(normalizedOwner, puzzleId);
        requireLegal(candidate.move.beforeFen(), played);
        if (candidate.move.beforeFen() == null || candidate.move.beforeFen().isBlank()) {
            throw new NoSuchElementException("Puzzle not found");
        }

        MultiPvResponse analysis = analyse(candidate.move.beforeFen());
        EngineLine first = analysis.lines().isEmpty() ? null : analysis.lines().getFirst();
        String bestMove = analysis.bestMove();
        if (bestMove == null || !bestMove.matches(UCI)) {
            throw new CoachUnavailableException("The engine did not return a legal move");
        }
        boolean correct = bestMove.equalsIgnoreCase(played);

        LocalDate today = LocalDate.now(clock.withZone(zone));
        Map<String, CoachPuzzleProgress> all =
                new java.util.LinkedHashMap<>(progressStore.load(normalizedOwner));
        CoachPuzzleProgress previous = all.get(puzzleId);
        CoachPuzzleProgress updated = nextProgress(previous, puzzleId, correct, today);
        all.put(puzzleId, updated);
        progressStore.save(normalizedOwner, List.copyOf(all.values()));

        List<String> line = first == null ? List.of(bestMove) : first.moves();
        if (line.isEmpty()) {
            line = List.of(bestMove);
        }
        CoachPuzzle updatedPuzzle = puzzle(candidate.game, candidate.move, updated, today);

        String message = correct
                ? "Correct. This position is scheduled again in "
                        + updated.intervalDays() + (updated.intervalDays() == 1 ? " day." : " days.")
                : "Not the best move. The engine preferred " + bestMove + ".";
        return new CoachPuzzleAttemptResponse(
                puzzleId,
                correct,
                played,
                bestMove,
                line,
                sanLine(candidate.move.beforeFen(), line),
                first == null ? null : first.centipawns(),
                first == null ? null : first.mateIn(),
                message,
                updatedPuzzle);
    }

    private CoachPuzzleProgress nextProgress(CoachPuzzleProgress previous, String puzzleId,
            boolean correct, LocalDate today) {
        int attempts = (previous == null ? 0 : previous.attempts()) + 1;
        int successes = (previous == null ? 0 : previous.successes()) + (correct ? 1 : 0);
        int streak = correct ? (previous == null ? 0 : previous.streak()) + 1 : 0;
        int interval = correct
                ? INTERVALS[Math.min(Math.max(streak, 1) - 1, INTERVALS.length - 1)]
                : 0;
        LocalDate due = correct ? today.plusDays(interval) : today.plusDays(1);
        return new CoachPuzzleProgress(
                puzzleId,
                attempts,
                successes,
                streak,
                interval,
                due.toString(),
                Instant.now(clock).toString());
    }

    private Candidate find(String owner, String puzzleId) {
        for (CoachGameRecord game : datasetStore.load(owner).games()) {
            for (CoachFlaggedMove move : game.flaggedMoves()) {
                if (isPuzzleMove(move) && id(game, move).equals(puzzleId)) {
                    return new Candidate(game, move);
                }
            }
        }
        throw new NoSuchElementException("Puzzle not found");
    }

    private boolean isPuzzleMove(CoachFlaggedMove move) {
        return move != null
                && move.beforeFen() != null && !move.beforeFen().isBlank()
                && move.uci() != null && move.uci().matches(UCI)
                && ("MISTAKE".equals(move.classification())
                        || "BLUNDER".equals(move.classification()));
    }

    private CoachPuzzle puzzle(CoachGameRecord game, CoachFlaggedMove move,
            CoachPuzzleProgress progress, LocalDate today) {
        String dueDate = progress == null ? null : progress.dueDate();
        boolean due = dueDate == null || dueOnOrBefore(dueDate, today);
        return new CoachPuzzle(
                id(game, move),
                game.url(),
                game.account(),
                game.color(),
                game.opponent(),
                game.opponentRating(),
                game.playedAt(),
                move.moveNumber(),
                move.ply(),
                move.beforeFen(),
                move.san(),
                move.uci(),
                move.classification(),
                move.centipawnLoss(),
                move.phase(),
                move.patterns(),
                dueDate,
                progress == null ? 0 : progress.attempts(),
                progress == null ? 0 : progress.successes(),
                progress == null ? 0 : progress.intervalDays(),
                due);
    }

    private boolean dueOnOrBefore(String value, LocalDate today) {
        try {
            return !LocalDate.parse(value).isAfter(today);
        } catch (DateTimeParseException malformed) {
            return true;
        }
    }

    private Comparator<CoachPuzzle> puzzleOrder() {
        return Comparator
                .comparing(CoachPuzzle::due).reversed()
                .thenComparing(puzzle -> puzzle.dueDate() == null ? "" : puzzle.dueDate())
                .thenComparing(puzzle -> puzzle.playedAt() == null ? "" : puzzle.playedAt(),
                        Comparator.reverseOrder())
                .thenComparing(CoachPuzzle::id);
    }

    private boolean inRatingRange(CoachGameRecord game, Integer minRating, Integer maxRating) {
        if (minRating == null && maxRating == null) {
            return true;
        }
        Integer rating = game.opponentRating();
        return rating != null
                && (minRating == null || rating >= minRating)
                && (maxRating == null || rating <= maxRating);
    }

    private boolean dateMatches(CoachGameRecord game, LocalDate date) {
        return date == null || date.equals(playedDate(game.playedAt()));
    }

    private LocalDate playedDate(String playedAt) {
        if (playedAt == null || playedAt.isBlank()) {
            return null;
        }
        String value = playedAt.trim();
        try {
            return Instant.parse(value).atZone(zone).toLocalDate();
        } catch (DateTimeParseException ignored) {
            // Try an offset or a plain date below.
        }
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(zone).toLocalDate();
        } catch (DateTimeParseException ignored) {
            // Fall through to a date-only value.
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private String id(CoachGameRecord game, CoachFlaggedMove move) {
        String key = (game.url() == null ? "" : game.url()) + "|" + move.ply() + "|"
                + move.uci() + "|" + (move.beforeFen() == null ? "" : move.beforeFen());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private String normalizeUci(String uci) {
        if (uci == null || !uci.trim().toLowerCase(Locale.ROOT).matches(UCI)) {
            throw new IllegalArgumentException("Invalid move");
        }
        return uci.trim().toLowerCase(Locale.ROOT);
    }

    private void requireLegal(String fen, String uci) {
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            for (Move move : board.legalMoves()) {
                if (move.toString().equalsIgnoreCase(uci)) {
                    return;
                }
            }
        } catch (RuntimeException malformed) {
            throw new IllegalArgumentException("Invalid puzzle position");
        }
        throw new IllegalArgumentException("Illegal move");
    }

    private MultiPvResponse analyse(String fen) {
        try {
            return engine.analyzeLines(fen, analysisDepth, 1);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CoachUnavailableException("The engine was interrupted");
        } catch (IOException unavailable) {
            throw new CoachUnavailableException("The chess engine is unavailable");
        }
    }

    private List<String> sanLine(String fen, List<String> uciMoves) {
        if (uciMoves.isEmpty()) {
            return List.of();
        }
        try {
            MoveList moves = new MoveList(fen);
            moves.loadFromText(String.join(" ", uciMoves));
            return List.of(moves.toSanArray());
        } catch (RuntimeException unconvertible) {
            LOG.debug("Could not convert puzzle line to SAN");
            return List.of();
        }
    }

    private record Candidate(CoachGameRecord game, CoachFlaggedMove move) {}
}
