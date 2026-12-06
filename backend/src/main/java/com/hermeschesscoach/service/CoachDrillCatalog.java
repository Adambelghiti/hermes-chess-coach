package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachRadarMetric;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The canonical training drills. The narrative and the training tracker share
 * this catalogue so a drill the player ticks off is exactly the drill the coach
 * recommended, and its id stays stable between requests.
 */
public final class CoachDrillCatalog {

    /** One drill: a stable id, the radar axis it targets, and its copy. */
    public record Drill(String id, String axis, String label, String description) {}

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("OPENING", "Opening"),
            Map.entry("MIDDLEGAME", "Middlegame"),
            Map.entry("ENDGAME", "Endgame"),
            Map.entry("TACTICS", "Tactics"),
            Map.entry("KING_SIDE", "King-side"),
            Map.entry("QUEEN_SIDE", "Queen-side"),
            Map.entry("PAWN_ENDGAME", "Pawn endgames"));

    private static final Map<String, String> DESCRIPTIONS = Map.ofEntries(
            Map.entry("OPENING",
                    "Replay yesterday's opening and write a one-line plan for move 10 (10 min)."),
            Map.entry("MIDDLEGAME",
                    "Do a five-minute blunder check before every middlegame move in your next game."),
            Map.entry("ENDGAME",
                    "Play three rook-and-pawn endgames against the engine (15 min)."),
            Map.entry("TACTICS",
                    "Solve ten puzzles on loose pieces and missed captures (10 min)."),
            Map.entry("KING_SIDE",
                    "Defend a king-side attack position for ten moves without moving a pawn (10 min)."),
            Map.entry("QUEEN_SIDE",
                    "Study one queen-side pawn structure and play the resulting position out (15 min)."),
            Map.entry("PAWN_ENDGAME",
                    "Play five king-and-pawn endgames to a conversion (15 min)."));

    private static final List<Drill> GENERIC = List.of(
            new Drill("GENERIC_1", null, "Game review",
                    "Review your highest-CPL game and mark the first move where the position turned (10 min)."),
            new Drill("GENERIC_2", null, "Blunder check",
                    "Before every middlegame move, check checks, captures and threats (5 min per game)."),
            new Drill("GENERIC_3", null, "Development goal",
                    "Play one 10-minute game with one goal: finish development before move 10."));

    private CoachDrillCatalog() {}

    /**
     * The three drills for a day: the weakest radar axes first, topped up with
     * generic drills when the day has fewer than three weaknesses.
     */
    public static List<Drill> forWeaknesses(List<CoachRadarMetric> weaknesses) {
        Map<String, Drill> drills = new LinkedHashMap<>();
        if (weaknesses != null) {
            List<CoachRadarMetric> ordered = weaknesses.stream()
                    .filter(java.util.Objects::nonNull)
                    .sorted(java.util.Comparator
                            .comparingInt(CoachRadarMetric::value).reversed())
                    .toList();
            for (CoachRadarMetric weakness : ordered) {
                if (drills.size() == 3) {
                    break;
                }
                if (weakness.value() <= 0 || !DESCRIPTIONS.containsKey(weakness.key())) {
                    continue;
                }
                drills.put(weakness.key(), new Drill(
                        weakness.key(), weakness.key(), weakness.label(),
                        DESCRIPTIONS.get(weakness.key())));
            }
        }
        for (Drill generic : GENERIC) {
            if (drills.size() == 3) {
                break;
            }
            drills.put(generic.id(), generic);
        }
        return new ArrayList<>(drills.values());
    }

    public static boolean isKnown(String drillId) {
        return drillId != null && (DESCRIPTIONS.containsKey(drillId)
                || GENERIC.stream().anyMatch(drill -> drill.id().equals(drillId)));
    }

    public static String descriptionFor(String axis) {
        return DESCRIPTIONS.getOrDefault(axis,
                "Review your last three losses and mark the first move where the position turned.");
    }

    public static List<String> genericDescriptions() {
        return GENERIC.stream().map(Drill::description).toList();
    }

    public static String labelFor(String axis) {
        return LABELS.getOrDefault(axis, axis);
    }
}
