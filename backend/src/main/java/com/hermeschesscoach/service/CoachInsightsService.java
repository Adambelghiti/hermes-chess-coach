package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachCount;
import com.hermeschesscoach.dto.CoachBrilliant;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachOpeningInsight;
import com.hermeschesscoach.dto.CoachOpeningReport;
import com.hermeschesscoach.dto.CoachPhaseInsight;
import com.hermeschesscoach.dto.CoachRadarMetric;
import com.hermeschesscoach.dto.CoachSessionReport;
import com.hermeschesscoach.dto.CoachTimeClassSplit;
import com.hermeschesscoach.dto.CoachTrendPoint;
import com.hermeschesscoach.dto.CoachWorstGame;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** Turns the persisted coach dataset into mistake hotspots and a daily report. */
@Service
public class CoachInsightsService {

    private static final List<String> MOVE_BUCKETS =
            List.of("1-10", "11-20", "21-30", "31-40", "41+");

    private static final Map<String, String> PHASE_LABELS = Map.of(
            "OPENING", "Opening",
            "MIDDLEGAME", "Middlegame",
            "ENDGAME", "Endgame");

    private static final Map<String, String> PIECE_LABELS = Map.of(
            "PAWN", "Pawn",
            "KNIGHT", "Knight",
            "BISHOP", "Bishop",
            "ROOK", "Rook",
            "QUEEN", "Queen",
            "KING", "King");

    private static final Map<String, String> PATTERN_LABELS = Map.of(
            "HANGING_PIECE", "Loose / hanging piece",
            "MISSED_CAPTURE", "Missed capture",
            "QUEEN_EARLY", "Early queen move");

    private static final Set<String> TACTICAL_PATTERNS = Set.of(
            "HANGING_PIECE",
            "MISSED_CAPTURE",
            "FORK",
            "PIN",
            "SKEWER",
            "DISCOVERED_ATTACK",
            "BACK_RANK");

    private final Clock clock;
    private final ZoneId zone;

    @Autowired
    public CoachInsightsService(@Value("${coach.time-zone:UTC}") String timeZone) {
        this(Clock.systemUTC(), ZoneId.of(timeZone));
    }

    CoachInsightsService(Clock clock, ZoneId zone) {
        this.clock = clock;
        this.zone = zone;
    }

    public CoachInsightsResponse build(CoachDataset dataset, List<String> accounts,
            Integer minRating, Integer maxRating) {
        return build(dataset, accounts, minRating, maxRating, null, 30);
    }

    public CoachInsightsResponse build(CoachDataset dataset, List<String> accounts,
            Integer minRating, Integer maxRating, LocalDate requestedDate) {
        return build(dataset, accounts, minRating, maxRating, requestedDate, 30);
    }

    public CoachInsightsResponse build(CoachDataset dataset, List<String> accounts,
            Integer minRating, Integer maxRating, LocalDate requestedDate, int requestedTrendDays) {
        if (minRating != null && maxRating != null && minRating > maxRating) {
            throw new IllegalArgumentException("minRating must not exceed maxRating");
        }
        if (requestedTrendDays < 7 || requestedTrendDays > 90) {
            throw new IllegalArgumentException("trendDays must be between 7 and 90");
        }

        LocalDate date = requestedDate == null
                ? LocalDate.now(clock.withZone(zone)).minusDays(1)
                : requestedDate;

        List<CoachGameRecord> games = dataset.games().stream()
                .filter(game -> inRatingRange(game, minRating, maxRating))
                .filter(game -> date.equals(playedDate(game.playedAt())))
                .toList();

        List<CoachFlaggedMove> flagged = games.stream()
                .flatMap(game -> game.flaggedMoves().stream())
                .toList();

        LocalDate trendStart = date.minusDays(requestedTrendDays - 1L);
        List<CoachGameRecord> windowGames = dataset.games().stream()
                .filter(game -> inRatingRange(game, minRating, maxRating))
                .filter(game -> {
                    LocalDate played = playedDate(game.playedAt());
                    return played != null && !played.isBefore(trendStart) && !played.isAfter(date);
                })
                .toList();
        List<CoachFlaggedMove> baselineFlagged = windowGames.stream()
                .filter(game -> !date.equals(playedDate(game.playedAt())))
                .flatMap(game -> game.flaggedMoves().stream())
                .toList();

        return new CoachInsightsResponse(
                accounts,
                dataset.generatedAt(),
                date.toString(),
                games.size(),
                flagged.size(),
                minRating,
                maxRating,
                daily(date, games),
                radar(flagged),
                openings(games),
                moveNumbers(flagged),
                phases(flagged),
                pieces(flagged),
                squares(flagged),
                patterns(flagged),
                trend(trendStart, date, windowGames),
                radar(baselineFlagged),
                requestedTrendDays,
                repertoire(windowGames),
                sessions(windowGames));
    }

    /** Brilliant moves across the dataset, newest first, for the replay gallery. */
    public List<CoachBrilliant> brilliants(CoachDataset dataset, Integer minRating,
            Integer maxRating, Integer requestedLimit) {
        if (minRating != null && maxRating != null && minRating > maxRating) {
            throw new IllegalArgumentException("minRating must not exceed maxRating");
        }
        int limit = requestedLimit == null ? 50 : requestedLimit;
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Brilliant limit must be between 1 and 100");
        }
        List<CoachBrilliant> brilliants = new ArrayList<>();
        for (CoachGameRecord game : dataset.games()) {
            if (!inRatingRange(game, minRating, maxRating)) {
                continue;
            }
            for (var move : game.brilliantGallery()) {
                brilliants.add(new CoachBrilliant(
                        game.url(),
                        game.account(),
                        game.color(),
                        game.opponent(),
                        game.opponentRating(),
                        game.result(),
                        game.playedAt(),
                        game.timeClass(),
                        move.moveNumber(),
                        move.ply(),
                        move.san(),
                        move.uci(),
                        move.beforeFen(),
                        move.afterFen(),
                        move.bestMove(),
                        move.centipawns(),
                        move.mateIn(),
                        move.sacrificeValue(),
                        move.reason()));
            }
        }
        return brilliants.stream()
                .sorted(Comparator.comparing(
                        (CoachBrilliant brilliant) -> brilliant.playedAt() == null
                                ? ""
                                : brilliant.playedAt()).reversed()
                        .thenComparing(CoachBrilliant::gameUrl,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparingInt(CoachBrilliant::moveNumber))
                .limit(limit)
                .toList();
    }

    private List<CoachTrendPoint> trend(LocalDate start, LocalDate end,
            List<CoachGameRecord> games) {
        Map<LocalDate, List<CoachGameRecord>> byDay = new HashMap<>();
        for (CoachGameRecord game : games) {
            LocalDate played = playedDate(game.playedAt());
            if (played != null) {
                byDay.computeIfAbsent(played, key -> new ArrayList<>()).add(game);
            }
        }

        List<CoachTrendPoint> points = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            List<CoachGameRecord> dayGames = byDay.getOrDefault(day, List.of());
            List<CoachFlaggedMove> flagged = dayGames.stream()
                    .flatMap(game -> game.flaggedMoves().stream())
                    .toList();
            int moves = dayGames.stream().mapToInt(CoachGameRecord::moveCount).sum();
            int mistakes = count(flagged, "MISTAKE");
            int blunders = count(flagged, "BLUNDER");
            List<CoachGameRecord> rated = dayGames.stream()
                    .filter(game -> game.averageCentipawnLoss() != null)
                    .toList();
            Double averageCpl = rated.isEmpty()
                    ? null
                    : round1(rated.stream()
                            .mapToDouble(CoachGameRecord::averageCentipawnLoss)
                            .average()
                            .orElse(0));
            Double per100 = moves == 0
                    ? null
                    : round1((mistakes + blunders) * 100.0 / moves);
            points.add(new CoachTrendPoint(
                    day.toString(),
                    dayGames.size(),
                    moves,
                    mistakes,
                    blunders,
                    dayGames.stream().mapToInt(CoachGameRecord::brilliantMoves).sum(),
                    averageCpl,
                    per100));
        }
        return points;
    }

    private List<CoachOpeningReport> repertoire(List<CoachGameRecord> games) {        Map<String, OpeningReportAccumulator> groups = new LinkedHashMap<>();
        for (CoachGameRecord game : games) {
            String eco = blank(game.eco()) ? "—" : game.eco();
            String name = blank(game.opening()) ? "Unknown opening" : game.opening();
            String color = blank(game.color()) ? "UNKNOWN" : game.color();
            groups.computeIfAbsent(eco + "|" + name + "|" + color,
                    key -> new OpeningReportAccumulator(eco, name, color)).add(game);
        }
        return groups.values().stream()
                .sorted(Comparator
                        .comparingInt((OpeningReportAccumulator group) -> group.losses).reversed()
                        .thenComparingDouble(OpeningReportAccumulator::winRate)
                        .thenComparing(group -> group.name))
                .limit(12)
                .map(OpeningReportAccumulator::report)
                .toList();
    }

    private CoachSessionReport sessions(List<CoachGameRecord> games) {
        List<GameMoment> moments = games.stream()
                .map(game -> new GameMoment(game, playedInstant(game.playedAt())))
                .filter(moment -> moment.instant() != null)
                .sorted(Comparator.comparing(GameMoment::instant))
                .toList();

        Map<String, TimeClassAccumulator> byClass = new LinkedHashMap<>();
        for (CoachGameRecord game : games) {
            String key = blank(game.timeClass())
                    ? "unknown"
                    : game.timeClass().trim().toLowerCase(Locale.ROOT);
            byClass.computeIfAbsent(key, TimeClassAccumulator::new).add(game);
        }
        List<CoachTimeClassSplit> timeClasses = byClass.values().stream()
                .sorted(Comparator.comparingInt(TimeClassAccumulator::games).reversed()
                        .thenComparing(TimeClassAccumulator::timeClass))
                .map(TimeClassAccumulator::split)
                .toList();

        String[] buckets = {"00-05", "06-11", "12-17", "18-23"};
        int[] bucketCounts = new int[buckets.length];
        for (GameMoment moment : moments) {
            int hour = moment.instant().atZone(zone).getHour();
            bucketCounts[Math.min(hour / 6, buckets.length - 1)]++;
        }
        List<CoachCount> timeOfDay = IntStream.range(0, buckets.length)
                .mapToObj(index -> new CoachCount(
                        buckets[index], bucketLabel(buckets[index]), bucketCounts[index]))
                .toList();

        int sessions = 0;
        long totalMinutes = 0;
        Instant sessionStart = null;
        Instant previous = null;
        for (GameMoment moment : moments) {
            if (previous == null
                    || Duration.between(previous, moment.instant()).toMinutes() > 30) {
                if (sessionStart != null) {
                    totalMinutes += Math.max(0, Duration.between(sessionStart, previous).toMinutes());
                }
                sessions++;
                sessionStart = moment.instant();
            }
            previous = moment.instant();
        }
        if (sessionStart != null) {
            totalMinutes += Math.max(0, Duration.between(sessionStart, previous).toMinutes());
        }
        double averageSessionMinutes = sessions == 0
                ? 0
                : round1((double) totalMinutes / sessions);

        int currentLossStreak = 0;
        int longestLossStreak = 0;
        int afterThreeBlunders = 0;
        int afterThreeMoves = 0;
        int totalBlunders = 0;
        int totalMoves = 0;
        for (GameMoment moment : moments) {
            CoachGameRecord game = moment.game();
            int moves = game.moveCount();
            int blunders = count(game.flaggedMoves(), "BLUNDER");
            totalBlunders += blunders;
            totalMoves += moves;
            if (currentLossStreak >= 3) {
                afterThreeBlunders += blunders;
                afterThreeMoves += moves;
            }
            if (outcome(game.result()) == Outcome.LOSS) {
                currentLossStreak++;
                longestLossStreak = Math.max(longestLossStreak, currentLossStreak);
            } else {
                currentLossStreak = 0;
            }
        }

        Double overall = totalMoves == 0
                ? null
                : round1(totalBlunders * 100.0 / totalMoves);
        Double afterThree = afterThreeMoves == 0
                ? null
                : round1(afterThreeBlunders * 100.0 / afterThreeMoves);

        return new CoachSessionReport(
                timeClasses,
                timeOfDay,
                sessions,
                averageSessionMinutes,
                longestLossStreak,
                afterThree,
                overall,
                tiltInsight(longestLossStreak, afterThree, overall));
    }

    private String bucketLabel(String bucket) {
        return switch (bucket) {
            case "00-05" -> "00:00–05:59";
            case "06-11" -> "06:00–11:59";
            case "12-17" -> "12:00–17:59";
            default -> "18:00–23:59";
        };
    }

    private String tiltInsight(int longestLossStreak, Double afterThree, Double overall) {
        if (afterThree != null && overall != null && overall > 0
                && afterThree >= overall * 1.5) {
            return "You blunder " + afterThree + " per 100 moves after three losses, vs "
                    + overall + " overall.";
        }
        if (longestLossStreak >= 3) {
            return "Longest loss streak: " + longestLossStreak
                    + " games. Watch for tilt before queuing again.";
        }
        return "No clear tilt signal in this window.";
    }

    private Instant playedInstant(String playedAt) {
        if (blank(playedAt)) {
            return null;
        }
        String value = playedAt.trim();
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            // Try an offset or a plain date below.
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ignored) {
            // Fall through to a date-only value.
        }
        try {
            return LocalDate.parse(value).atStartOfDay(zone).toInstant();
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static Outcome outcome(String result) {
        if (result == null) {
            return Outcome.LOSS;
        }
        String value = result.trim().toLowerCase(Locale.ROOT);
        if ("win".equals(value)) {
            return Outcome.WIN;
        }
        if (Set.of("agreed", "draw", "repetition", "insufficient", "50move", "stalemate",
                "timevsinsufficient").contains(value)) {
            return Outcome.DRAW;
        }
        return Outcome.LOSS;
    }

    private boolean inRatingRange(CoachGameRecord game, Integer minRating, Integer maxRating) {        if (minRating == null && maxRating == null) {
            return true;
        }
        Integer rating = game.opponentRating();
        if (rating == null) {
            return false;
        }
        return (minRating == null || rating >= minRating)
                && (maxRating == null || rating <= maxRating);
    }

    /**
     * Datasets contain both plain ISO dates and full instants. An instant is
     * mapped into the configured coach time zone before its calendar day is
     * compared, so a late-night game is counted on the day the player saw.
     */
    private LocalDate playedDate(String playedAt) {
        if (blank(playedAt)) {
            return null;
        }
        String value = playedAt.trim();
        try {
            return Instant.parse(value).atZone(zone).toLocalDate();
        } catch (DateTimeParseException ignored) {
            // Not a Z/instant value; try an offset or a plain date below.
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

    private CoachDailySummary daily(LocalDate date, List<CoachGameRecord> games) {
        List<CoachFlaggedMove> flagged = games.stream()
                .flatMap(game -> game.flaggedMoves().stream())
                .toList();

        int mistakes = count(flagged, "MISTAKE");
        int blunders = count(flagged, "BLUNDER");
        int brilliants = games.stream().mapToInt(CoachGameRecord::brilliantMoves).sum();

        List<CoachGameRecord> rated = games.stream()
                .filter(game -> game.averageCentipawnLoss() != null)
                .toList();
        Double averageCpl = rated.isEmpty()
                ? null
                : round1(rated.stream()
                        .mapToDouble(CoachGameRecord::averageCentipawnLoss)
                        .average()
                        .orElse(0));

        CoachWorstGame worst = rated.stream()
                .max(Comparator.comparingDouble(CoachGameRecord::averageCentipawnLoss)
                        .thenComparing(game -> game.url() == null ? "" : game.url()))
                .map(game -> new CoachWorstGame(
                        game.url(),
                        game.account(),
                        game.color(),
                        game.opponent(),
                        game.opponentRating(),
                        game.result(),
                        game.playedAt(),
                        game.moveCount(),
                        count(game.flaggedMoves(), "BLUNDER"),
                        round1(game.averageCentipawnLoss())))
                .orElse(null);

        return new CoachDailySummary(
                date.toString(),
                games.size(),
                mistakes,
                blunders,
                brilliants,
                averageCpl,
                worst);
    }

    private int count(List<CoachFlaggedMove> flagged, String classification) {
        return (int) flagged.stream()
                .filter(move -> classification.equals(move.classification()))
                .count();
    }

    private List<CoachRadarMetric> radar(List<CoachFlaggedMove> flagged) {
        int total = flagged.size();
        return List.of(
                radarMetric("OPENING", "Opening",
                        flagged.stream().filter(move -> "OPENING".equals(move.phase())).count(), total),
                radarMetric("MIDDLEGAME", "Middlegame",
                        flagged.stream().filter(move -> "MIDDLEGAME".equals(move.phase())).count(), total),
                radarMetric("ENDGAME", "Endgame",
                        flagged.stream().filter(move -> "ENDGAME".equals(move.phase())).count(), total),
                radarMetric("TACTICS", "Tactics",
                        flagged.stream().filter(this::isTactical).count(), total),
                radarMetric("KING_SIDE", "King-side",
                        flagged.stream().filter(move -> isKingSide(move.square())).count(), total),
                radarMetric("QUEEN_SIDE", "Queen-side",
                        flagged.stream().filter(move -> isQueenSide(move.square())).count(), total),
                radarMetric("PAWN_ENDGAME", "Pawn endgames",
                        flagged.stream()
                                .filter(move -> "ENDGAME".equals(move.phase()))
                                .filter(move -> "PAWN".equals(move.piece()))
                                .count(), total));
    }

    private CoachRadarMetric radarMetric(String key, String label, long count, int total) {
        int value = total == 0 ? 0 : (int) Math.round(count * 100.0 / total);
        return new CoachRadarMetric(key, label, (int) count, value);
    }

    private boolean isTactical(CoachFlaggedMove move) {
        return move.patterns().stream().anyMatch(TACTICAL_PATTERNS::contains);
    }

    private boolean isKingSide(String square) {
        return square != null && square.length() >= 1 && square.charAt(0) >= 'e'
                && square.charAt(0) <= 'h';
    }

    private boolean isQueenSide(String square) {
        return square != null && square.length() >= 1 && square.charAt(0) >= 'a'
                && square.charAt(0) <= 'd';
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private List<CoachOpeningInsight> openings(List<CoachGameRecord> games) {
        Map<String, OpeningAccumulator> groups = new LinkedHashMap<>();
        for (CoachGameRecord game : games) {
            String eco = blank(game.eco()) ? "—" : game.eco();
            String name = blank(game.opening()) ? "Unknown opening" : game.opening();
            OpeningAccumulator accumulator =
                    groups.computeIfAbsent(eco + "|" + name, key -> new OpeningAccumulator(eco, name));
            accumulator.games.add(game.url());
            for (CoachFlaggedMove move : game.flaggedMoves()) {
                accumulator.count++;
                if (accumulator.examples.size() < 3) {
                    accumulator.examples.add(move.san() + " (move " + move.moveNumber() + ")");
                }
            }
        }
        return groups.values().stream()
                .filter(group -> group.count > 0)
                .sorted(Comparator.comparingInt((OpeningAccumulator group) -> group.count).reversed()
                        .thenComparing(group -> group.name))
                .limit(8)
                .map(group -> new CoachOpeningInsight(
                        group.eco, group.name, group.count, group.games.size(), group.examples))
                .toList();
    }

    private List<CoachCount> moveNumbers(List<CoachFlaggedMove> flagged) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        MOVE_BUCKETS.forEach(bucket -> counts.put(bucket, 0));
        for (CoachFlaggedMove move : flagged) {
            counts.merge(bucket(move.moveNumber()), 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .map(entry -> new CoachCount(entry.getKey(), entry.getKey() + " moves", entry.getValue()))
                .toList();
    }

    private String bucket(int moveNumber) {
        if (moveNumber <= 10) return "1-10";
        if (moveNumber <= 20) return "11-20";
        if (moveNumber <= 30) return "21-30";
        if (moveNumber <= 40) return "31-40";
        return "41+";
    }

    private List<CoachPhaseInsight> phases(List<CoachFlaggedMove> flagged) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (String phase : List.of("OPENING", "MIDDLEGAME", "ENDGAME")) {
            counts.put(phase, new int[2]);
        }
        for (CoachFlaggedMove move : flagged) {
            int[] sides = counts.computeIfAbsent(move.phase(), key -> new int[2]);
            if ("WHITE".equals(move.color())) {
                sides[0]++;
            } else {
                sides[1]++;
            }
        }
        return counts.entrySet().stream()
                .map(entry -> new CoachPhaseInsight(
                        entry.getKey(),
                        PHASE_LABELS.getOrDefault(entry.getKey(), entry.getKey()),
                        entry.getValue()[0],
                        entry.getValue()[1]))
                .toList();
    }

    private List<CoachCount> pieces(List<CoachFlaggedMove> flagged) {
        Map<String, Integer> counts = new HashMap<>();
        for (CoachFlaggedMove move : flagged) {
            counts.merge(move.piece(), 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> new CoachCount(
                        entry.getKey(),
                        PIECE_LABELS.getOrDefault(entry.getKey(), entry.getKey()),
                        entry.getValue()))
                .toList();
    }

    private List<CoachCount> squares(List<CoachFlaggedMove> flagged) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (char file = 'a'; file <= 'h'; file++) {
            for (char rank = '1'; rank <= '8'; rank++) {
                counts.put("" + file + rank, 0);
            }
        }
        for (CoachFlaggedMove move : flagged) {
            counts.computeIfPresent(move.square(), (key, value) -> value + 1);
        }
        return counts.entrySet().stream()
                .map(entry -> new CoachCount(entry.getKey(), entry.getKey(), entry.getValue()))
                .toList();
    }

    private List<CoachCount> patterns(List<CoachFlaggedMove> flagged) {
        Map<String, Integer> counts = new HashMap<>();
        int unclassified = 0;
        for (CoachFlaggedMove move : flagged) {
            if (move.patterns().isEmpty()) {
                unclassified++;
            } else {
                for (String pattern : move.patterns()) {
                    counts.merge(pattern, 1, Integer::sum);
                }
            }
        }
        if (unclassified > 0) {
            counts.put("UNCLASSIFIED", unclassified);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> new CoachCount(
                        entry.getKey(),
                        PATTERN_LABELS.getOrDefault(entry.getKey(),
                                "UNCLASSIFIED".equals(entry.getKey())
                                        ? "Other / unclassified"
                                        : entry.getKey().toLowerCase(Locale.ROOT).replace('_', ' ')),
                        entry.getValue()))
                .toList();
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static final class OpeningAccumulator {
        private final String eco;
        private final String name;
        private final Set<String> games = new LinkedHashSet<>();
        private final List<String> examples = new ArrayList<>();
        private int count;

        private OpeningAccumulator(String eco, String name) {
            this.eco = eco;
            this.name = name;
        }
    }

    private enum Outcome { WIN, DRAW, LOSS }

    private record GameMoment(CoachGameRecord game, Instant instant) {}

    private static final class OpeningReportAccumulator {
        private final String eco;
        private final String name;
        private final String color;
        private int games;
        private int wins;
        private int losses;
        private int draws;
        private int mistakes;
        private int blunders;
        private int moves;
        private int cplSamples;
        private double cplTotal;

        private OpeningReportAccumulator(String eco, String name, String color) {
            this.eco = eco;
            this.name = name;
            this.color = color;
        }

        private void add(CoachGameRecord game) {
            games++;
            moves += game.moveCount();
            switch (outcome(game.result())) {
                case WIN -> wins++;
                case DRAW -> draws++;
                default -> losses++;
            }
            if (game.averageCentipawnLoss() != null) {
                cplTotal += game.averageCentipawnLoss();
                cplSamples++;
            }
            for (CoachFlaggedMove move : game.flaggedMoves()) {
                if ("MISTAKE".equals(move.classification())) {
                    mistakes++;
                } else if ("BLUNDER".equals(move.classification())) {
                    blunders++;
                }
            }
        }

        private double winRate() {
            return games == 0 ? 0 : round1(wins * 100.0 / games);
        }

        private CoachOpeningReport report() {
            Double averageCpl = cplSamples == 0
                    ? null
                    : round1(cplTotal / cplSamples);
            Double per100 = moves == 0
                    ? null
                    : round1((mistakes + blunders) * 100.0 / moves);
            return new CoachOpeningReport(eco, name, color, games, wins, losses, draws,
                    winRate(), averageCpl, mistakes, blunders, per100);
        }
    }

    private static final class TimeClassAccumulator {
        private final String timeClass;
        private int games;
        private int wins;
        private int losses;
        private int draws;
        private int mistakes;
        private int blunders;
        private int moves;
        private int cplSamples;
        private double cplTotal;

        private TimeClassAccumulator(String timeClass) {
            this.timeClass = timeClass;
        }

        private void add(CoachGameRecord game) {
            games++;
            moves += game.moveCount();
            switch (outcome(game.result())) {
                case WIN -> wins++;
                case DRAW -> draws++;
                default -> losses++;
            }
            if (game.averageCentipawnLoss() != null) {
                cplTotal += game.averageCentipawnLoss();
                cplSamples++;
            }
            for (CoachFlaggedMove move : game.flaggedMoves()) {
                if ("MISTAKE".equals(move.classification())) {
                    mistakes++;
                } else if ("BLUNDER".equals(move.classification())) {
                    blunders++;
                }
            }
        }

        private int games() {
            return games;
        }

        private String timeClass() {
            return timeClass;
        }

        private CoachTimeClassSplit split() {
            double winRate = games == 0
                    ? 0
                    : round1(wins * 100.0 / games);
            Double averageCpl = cplSamples == 0
                    ? null
                    : round1(cplTotal / cplSamples);
            Double per100 = moves == 0
                    ? null
                    : round1((mistakes + blunders) * 100.0 / moves);
            return new CoachTimeClassSplit(timeClass, games, wins, losses, draws,
                    winRate, averageCpl, per100);
        }
    }
}
