package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import com.hermeschesscoach.dto.AnalyzedMoveResponse;
import com.hermeschesscoach.dto.BrilliantMoveResponse;
import com.hermeschesscoach.dto.ChessArchivesResponse;
import com.hermeschesscoach.dto.ChessGamePlayer;
import com.hermeschesscoach.dto.ChessGameResponse;
import com.hermeschesscoach.dto.ChessMonthlyGamesResponse;
import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.model.CoachBrilliantMove;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import com.hermeschesscoach.model.MoveClassification;
import com.hermeschesscoach.operations.CoachMetrics;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Imports the previous day's games for the configured accounts, analyses them
 * once, and persists only the mistakes/blunders and daily metrics needed by the
 * insights view. A cached game is never re-analysed unless the dataset is
 * deleted or the stored metrics predate the current metrics version.
 */
@Service
public class CoachIngestionService {

    private static final Logger LOG = LoggerFactory.getLogger(CoachIngestionService.class);
    private static final Pattern ARCHIVE = Pattern.compile(".*/games/(\\d{4})/(\\d{1,2})/?$");
    private static final int MAX_MONTHS = 12;

    private final ChessComService chessCom;
    private final GameReviewService reviews;
    private final CoachAccountService accounts;
    private final CoachStore store;
    private final CoachPatternService patterns;
    private final int maxGamesPerAccount;
    private final int depth;
    private final Clock clock;
    private final ZoneId zone;
    private final ApplicationEventPublisher events;
    private final CoachMetrics metrics;
    private final ExecutorService executor;
    private final Map<String, AtomicReference<CoachRefreshStatus>> statuses =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Autowired
    public CoachIngestionService(
            ChessComService chessCom,
            GameReviewService reviews,
            CoachAccountService accounts,
            CoachStore store,
            CoachPatternService patterns,
            @Value("${coach.max-games-per-account:50}") int maxGamesPerAccount,
            @Value("${coach.analysis-depth:12}") int depth,
            @Value("${coach.time-zone:UTC}") String timeZone,
            CoachMetrics metrics) {
        this(chessCom, reviews, accounts, store, patterns, maxGamesPerAccount, depth,
                Clock.systemUTC(), ZoneId.of(timeZone), event -> { }, metrics);
    }

    CoachIngestionService(
            ChessComService chessCom,
            GameReviewService reviews,
            CoachAccountService accounts,
            CoachStore store,
            CoachPatternService patterns,
            int maxGamesPerAccount,
            int depth,
            Clock clock,
            ZoneId zone) {
        this(chessCom, reviews, accounts, store, patterns, maxGamesPerAccount, depth,
                clock, zone, event -> { }, CoachMetrics.noop());
    }

    CoachIngestionService(
            ChessComService chessCom,
            GameReviewService reviews,
            CoachAccountService accounts,
            CoachStore store,
            CoachPatternService patterns,
            int maxGamesPerAccount,
            int depth,
            Clock clock,
            ZoneId zone,
            ApplicationEventPublisher events) {
        this(chessCom, reviews, accounts, store, patterns, maxGamesPerAccount, depth,
                clock, zone, events, CoachMetrics.noop());
    }

    CoachIngestionService(
            ChessComService chessCom,
            GameReviewService reviews,
            CoachAccountService accounts,
            CoachStore store,
            CoachPatternService patterns,
            int maxGamesPerAccount,
            int depth,
            Clock clock,
            ZoneId zone,
            ApplicationEventPublisher events,
            CoachMetrics metrics) {
        if (maxGamesPerAccount < 1 || maxGamesPerAccount > 50) {
            throw new IllegalArgumentException("Coach game limit must be 1–50 per account");
        }
        if (depth < 1 || depth > 20) {
            throw new IllegalArgumentException("Coach analysis depth must be 1–20");
        }
        this.chessCom = chessCom;
        this.reviews = reviews;
        this.accounts = accounts;
        this.store = store;
        this.patterns = patterns;
        this.maxGamesPerAccount = maxGamesPerAccount;
        this.depth = depth;
        this.clock = clock;
        this.zone = zone;
        this.events = events;
        this.metrics = metrics == null ? CoachMetrics.noop() : metrics;
        this.executor = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("coach-refresh-").factory());
    }

    public synchronized CoachRefreshStatus start() {
        return start(CoachOwner.DEFAULT);
    }

    public synchronized CoachRefreshStatus start(String owner) {
        String normalized = CoachOwner.normalize(owner);
        if (!accounts.configured()) {
            throw new IllegalStateException(
                    "Set COACH_ACCOUNTS to the two Chess.com usernames before refreshing");
        }
        AtomicReference<CoachRefreshStatus> status = statusFor(normalized);
        CoachRefreshStatus current = status.get();
        if ("RUNNING".equals(current.state())) {
            return current;
        }
        CoachRefreshStatus running = new CoachRefreshStatus(
                "RUNNING", 0, 0, "Fetching yesterday's games…", Instant.now().toString(), null,
                accounts.accounts());
        status.set(running);
        executor.execute(() -> refresh(normalized));
        return running;
    }

    public CoachRefreshStatus status() {
        return status(CoachOwner.DEFAULT);
    }

    public CoachRefreshStatus status(String owner) {
        return statusFor(CoachOwner.normalize(owner)).get();
    }

    private AtomicReference<CoachRefreshStatus> statusFor(String owner) {
        return statuses.computeIfAbsent(owner,
                key -> new AtomicReference<>(CoachRefreshStatus.idle(accounts.accounts())));
    }

    private void refresh(String owner) {
        AtomicReference<CoachRefreshStatus> status = statusFor(owner);
        String startedAt = status.get().startedAt();
        long startedNanos = System.nanoTime();
        int completed = 0;
        int total = 0;
        try {
            CoachDataset previous = store.load(owner);
            Map<String, CoachGameRecord> byUrl = new LinkedHashMap<>();
            for (CoachGameRecord game : previous.games()) {
                if (game.url() != null) {
                    byUrl.put(game.url(), game);
                }
            }

            List<Candidate> candidates = new ArrayList<>();
            LocalDate targetDate = LocalDate.now(clock.withZone(zone)).minusDays(1);
            for (String account : accounts.accounts()) {
                candidates.addAll(gamesFor(account, targetDate));
            }

            List<Candidate> pending = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Candidate candidate : candidates) {
                CoachGameRecord cached = byUrl.get(candidate.game.url());
                boolean stale = cached == null || !cached.hasCurrentMetrics();
                if (stale && seen.add(candidate.game.url())) {
                    pending.add(candidate);
                }
            }

            total = pending.size();
            status.set(new CoachRefreshStatus("RUNNING", 0, total,
                    total == 0 ? "Everything is already up to date." : "Analysing games…",
                    startedAt, null, accounts.accounts()));

            for (Candidate candidate : pending) {
                CoachGameRecord record = analyse(candidate);
                byUrl.put(record.url(), record);
                completed++;
                status.set(new CoachRefreshStatus("RUNNING", completed, total,
                        "Analysed " + completed + " of " + total + " games.",
                        startedAt, null, accounts.accounts()));
            }

            CoachDataset saved = new CoachDataset(
                    Instant.now().toString(), List.copyOf(byUrl.values()));
            store.save(owner, saved);
            CoachRefreshStatus succeeded = new CoachRefreshStatus("SUCCEEDED", completed, total,
                    total == 0 ? "Everything is already up to date."
                            : "Imported " + completed + " new game" + (completed == 1 ? "" : "s") + ".",
                    startedAt, Instant.now().toString(), accounts.accounts());
            status.set(succeeded);
            metrics.refreshFinished(
                    java.time.Duration.ofNanos(System.nanoTime() - startedNanos), true);
            try {
                events.publishEvent(new CoachRefreshCompletedEvent(succeeded, saved, targetDate));
            } catch (RuntimeException listenerFailure) {
                // Notifications are best-effort: the dataset is already saved, so a
                // broken listener must not turn a successful refresh into a failure.
                LOG.warn("Coach refresh completed but a completion listener failed", listenerFailure);
            }
        } catch (Exception failure) {
            LOG.warn("Coach refresh failed after {} of {} games", completed, total, failure);
            metrics.refreshFinished(
                    java.time.Duration.ofNanos(System.nanoTime() - startedNanos), false);
            String message = failure.getMessage();
            status.set(new CoachRefreshStatus("FAILED", completed, total,
                    "Refresh failed" + (message == null || message.isBlank() ? "." : ": " + message),
                    startedAt, Instant.now().toString(), accounts.accounts()));
        }
    }

    private List<Candidate> gamesFor(String account, LocalDate targetDate) {
        ChessArchivesResponse archives = chessCom.getArchives(account);
        List<String> urls = archives.archives() == null ? List.of() : archives.archives();
        List<Candidate> games = new ArrayList<>();
        int months = 0;
        YearMonth targetMonth = YearMonth.from(targetDate);
        for (int index = urls.size() - 1;
                index >= 0 && games.size() < maxGamesPerAccount && months < MAX_MONTHS;
                index--, months++) {
            int[] yearMonth = parseArchive(urls.get(index));
            if (yearMonth == null) {
                continue;
            }
            YearMonth archiveMonth = YearMonth.of(yearMonth[0], yearMonth[1]);
            if (archiveMonth.isBefore(targetMonth)) {
                // Archives are sorted chronologically, so nothing older can match.
                break;
            }
            ChessMonthlyGamesResponse monthly =
                    chessCom.getMonthlyGames(account, yearMonth[0], yearMonth[1]);
            if (monthly.games() == null) {
                continue;
            }
            List<ChessGameResponse> month = new ArrayList<>(monthly.games());
            month.sort(Comparator
                    .comparingLong((ChessGameResponse game) ->
                            game.endTime() == null ? 0L : game.endTime())
                    .reversed());
            for (ChessGameResponse game : month) {
                if (games.size() >= maxGamesPerAccount) {
                    break;
                }
                if (!targetDate.equals(playedDate(game.endTime()))) {
                    continue;
                }
                Candidate candidate = candidate(account, game);
                if (candidate != null) {
                    games.add(candidate);
                }
            }
        }
        return games;
    }

    private LocalDate playedDate(Long endTime) {
        return endTime == null
                ? null
                : Instant.ofEpochSecond(endTime).atZone(zone).toLocalDate();
    }

    private Candidate candidate(String account, ChessGameResponse game) {
        if (game.url() == null || game.pgn() == null || game.pgn().isBlank()) {
            return null;
        }
        ChessGamePlayer white = game.white();
        ChessGamePlayer black = game.black();
        boolean asWhite = white != null && account.equalsIgnoreCase(white.username());
        boolean asBlack = black != null && account.equalsIgnoreCase(black.username());
        if (!asWhite && !asBlack) {
            return null;
        }
        ChessGamePlayer opponent = asWhite ? black : white;
        String color = asWhite ? "WHITE" : "BLACK";
        String result = asWhite
                ? white.result()
                : black.result();
        return new Candidate(game, account, color, opponent, result);
    }

    private CoachGameRecord analyse(Candidate candidate) throws Exception {
        GameAnalysisResponse review = reviews.analyzeGame(candidate.game.pgn(), depth);
        List<CoachFlaggedMove> flagged = new ArrayList<>();
        List<CoachBrilliantMove> brilliantGallery = new ArrayList<>();
        int brilliantMoves = 0;
        int cplSamples = 0;
        double cplTotal = 0;
        for (AnalyzedMoveResponse analysed : review.moves()) {
            PlayedMove move = analysed.move();
            if (!candidate.color.equals(move.color()) || analysed.analysis() == null) {
                continue;
            }
            MoveClassification classification = analysed.analysis().classification();
            Integer centipawnLoss = analysed.analysis().centipawnLoss();
            if (centipawnLoss != null) {
                cplTotal += centipawnLoss;
                cplSamples++;
            }
            boolean brilliant = classification == MoveClassification.BRILLIANT
                    || (analysed.brilliantDetails() != null
                            && analysed.brilliantDetails().brilliant());
            if (brilliant) {
                brilliantMoves++;
                BrilliantMoveResponse details = analysed.brilliantDetails();
                brilliantGallery.add(new CoachBrilliantMove(
                        move.ply(),
                        move.moveNumber(),
                        move.color(),
                        move.san(),
                        move.uci(),
                        move.beforeFen(),
                        move.afterFen(),
                        analysed.analysis().bestMove(),
                        analysed.analysis().afterEvaluation(),
                        analysed.analysis().afterMateIn(),
                        details == null ? null : details.sacrificeValue(),
                        details == null ? "Classified brilliant" : details.reason()));
            }
            if (classification != MoveClassification.MISTAKE
                    && classification != MoveClassification.BLUNDER) {
                continue;
            }
            String piece = pieceAt(move.beforeFen(), move.uci());
            String square = move.uci().substring(2, 4);
            flagged.add(new CoachFlaggedMove(
                    move.ply(),
                    move.moveNumber(),
                    move.color(),
                    move.san(),
                    move.uci(),
                    move.beforeFen(),
                    move.afterFen(),
                    classification.name(),
                    centipawnLoss,
                    phaseFor(move.beforeFen(), move.moveNumber()),
                    piece,
                    square,
                    patterns.detect(move.beforeFen(), move.afterFen(), move.uci(),
                            piece, move.moveNumber())));
        }

        Double averageCpl = cplSamples == 0 ? null : round1(cplTotal / cplSamples);

        String pgn = candidate.game.pgn();
        return new CoachGameRecord(
                candidate.game.url(),
                candidate.account,
                candidate.color,
                candidate.opponent == null ? null : candidate.opponent.rating(),
                candidate.opponent == null ? null : candidate.opponent.username(),
                candidate.result,
                date(candidate.game.endTime()),
                extractTag(pgn, "ECO"),
                openingName(pgn),
                review.moveCount(),
                flagged,
                brilliantMoves,
                averageCpl,
                CoachGameRecord.CURRENT_METRICS_VERSION,
                candidate.game.timeClass(),
                brilliantGallery);
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private String pieceAt(String fen, String uci) {
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            Piece piece = board.getPiece(Square.valueOf(uci.substring(0, 2).toUpperCase(Locale.ROOT)));
            return piece == Piece.NONE ? "PAWN" : piece.getPieceType().name();
        } catch (RuntimeException malformed) {
            return "PAWN";
        }
    }

    private String phaseFor(String fen, int moveNumber) {
        if (moveNumber <= 10) {
            return "OPENING";
        }
        int majorPieces = 0;
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            for (Square square : Square.values()) {
                Piece piece = board.getPiece(square);
                if (piece == Piece.NONE) {
                    continue;
                }
                switch (piece.getPieceType()) {
                    case QUEEN, ROOK, KNIGHT, BISHOP -> majorPieces++;
                    default -> { }
                }
            }
        } catch (RuntimeException malformed) {
            return "MIDDLEGAME";
        }
        return majorPieces <= 6 ? "ENDGAME" : "MIDDLEGAME";
    }

    private String openingName(String pgn) {
        String opening = extractTag(pgn, "Opening");
        if (opening != null && !opening.isBlank()) {
            return opening;
        }
        String ecoUrl = extractTag(pgn, "ECOUrl");
        if (ecoUrl != null && !ecoUrl.isBlank()) {
            String last = ecoUrl.substring(ecoUrl.lastIndexOf('/') + 1);
            if (!last.isBlank()) {
                return last.replace('-', ' ');
            }
        }
        return "Unknown opening";
    }

    private String extractTag(String pgn, String tag) {
        Matcher matcher = Pattern.compile(
                "(?m)^\\s*\\[" + Pattern.quote(tag) + "\\s+\"([^\"]*)\"\\s*\\]").matcher(pgn);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String date(Long endTime) {
        return endTime == null ? null : Instant.ofEpochSecond(endTime).toString();
    }

    private int[] parseArchive(String url) {
        if (url == null) {
            return null;
        }
        Matcher matcher = ARCHIVE.matcher(url);
        if (!matcher.matches()) {
            return null;
        }
        return new int[]{Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))};
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    private record Candidate(
            ChessGameResponse game,
            String account,
            String color,
            ChessGamePlayer opponent,
            String result) {}
}
