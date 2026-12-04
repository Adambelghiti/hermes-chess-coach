package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachCount;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachOpeningInsight;
import com.hermeschesscoach.dto.CoachPhaseInsight;
import com.hermeschesscoach.dto.CoachRadarMetric;
import com.hermeschesscoach.dto.CoachTrendPoint;
import com.hermeschesscoach.dto.CoachWorstGame;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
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
                requestedTrendDays);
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

    private boolean inRatingRange(CoachGameRecord game, Integer minRating, Integer maxRating) {
        if (minRating == null && maxRating == null) {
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

    private double round1(double value) {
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
}
