package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachCount;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.dto.CoachPhaseInsight;
import com.hermeschesscoach.dto.CoachRadarMetric;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Produces a short coaching note from aggregate statistics. The deterministic
 * rule-based note and the drills are always available; the local model can
 * replace only the prose, never the training plan.
 */
@Service
public class CoachNarrativeService {

    private static final String SYSTEM_PROMPT = """
            You are a concise chess grandmaster coach. Use only the aggregate
            statistics provided. Write two or three short sentences of specific,
            encouraging advice and name the single most useful training focus.
            Do not invent games, openings, opponents or move details. Answer in
            English, without markdown headings or bullet points.
            """;

    private final CoachAiClient ai;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public CoachNarrativeService(CoachAiClient ai) {
        this.ai = ai;
    }

    public CoachNarrativeResponse narrate(CoachInsightsResponse insights) {
        if (insights == null) {
            return new CoachNarrativeResponse(
                    null, "RULE_BASED", "No games to review",
                    "There is no analysed day yet. Refresh the coach after your next "
                            + "Chess.com session and I will build a training plan from the result.",
                    genericDrills(), Instant.now().toString());
        }

        List<CoachRadarMetric> weaknesses = insights.radar().stream()
                .filter(metric -> metric.value() > 0)
                .sorted(Comparator.comparingInt(CoachRadarMetric::value).reversed())
                .toList();
        CoachRadarMetric weakest = weaknesses.isEmpty() ? null : weaknesses.getFirst();

        String narrative = fallback(insights, weakest);
        String source = "RULE_BASED";
        if (ai.enabled() && insights.games() > 0) {
            String answer = ai.generate(SYSTEM_PROMPT, prompt(insights));
            if (answer != null && !answer.isBlank()) {
                narrative = answer.trim();
                source = "AI";
            }
        }

        return new CoachNarrativeResponse(
                insights.date(),
                source,
                headline(insights, weakest),
                narrative,
                drills(insights, weaknesses),
                Instant.now().toString());
    }

    private String headline(CoachInsightsResponse insights, CoachRadarMetric weakest) {
        if (insights.games() == 0) {
            return "No games on " + insights.date();
        }
        if (weakest == null) {
            return "A balanced day - keep collecting data";
        }
        return "Training focus: " + weakest.label();
    }

    private String fallback(CoachInsightsResponse insights, CoachRadarMetric weakest) {
        if (insights.games() == 0) {
            return "No games were found for " + insights.date()
                    + ". Play a practice game or refresh after your next Chess.com session, "
                    + "then I will turn the mistakes into a short training plan.";
        }

        CoachDailySummary daily = insights.daily();
        int mistakes = daily == null ? 0 : daily.mistakes();
        int blunders = daily == null ? 0 : daily.blunders();
        int brilliants = daily == null ? 0 : daily.brilliantMoves();
        Double averageCpl = daily == null ? null : daily.averageCentipawnLoss();

        StringBuilder text = new StringBuilder();
        text.append("On ").append(insights.date()).append(" you played ")
                .append(insights.games()).append(insights.games() == 1 ? " game" : " games")
                .append(": ").append(mistakes).append(mistakes == 1 ? " mistake" : " mistakes")
                .append(", ").append(blunders).append(blunders == 1 ? " blunder" : " blunders")
                .append(" and ").append(brilliants)
                .append(brilliants == 1 ? " brilliant move" : " brilliant moves").append(". ");
        if (averageCpl != null) {
            text.append("Your average centipawn loss was ").append(averageCpl).append(". ");
        }
        if (weakest != null) {
            text.append("The clearest leak is ")
                    .append(weakest.label().toLowerCase(Locale.ROOT))
                    .append(" (").append(weakest.value()).append("% of flagged moves). ");
            text.append(advice(weakest.key()));
        } else {
            text.append("No single phase dominates your mistakes yet, so keep collecting games. ");
            text.append(advice(null));
        }
        return text.toString().trim();
    }

    private String advice(String axis) {
        if (axis == null) {
            return "Review your last three losses and mark the first move where the "
                    + "position turned; that move is your next training target.";
        }
        return switch (axis) {
            case "OPENING" -> "Replay your first ten moves and finish development before "
                    + "starting an attack.";
            case "MIDDLEGAME" -> "Before every middlegame move, scan for loose pieces, "
                    + "checks and captures.";
            case "ENDGAME" -> "Practise converting a small material edge with an active king "
                    + "and a passed pawn.";
            case "TACTICS" -> "Train short tactics puzzles so loose pieces and missed captures "
                    + "become automatic to spot.";
            case "KING_SIDE" -> "Keep a defender near your castled king and avoid unnecessary "
                    + "king-side pawn pushes.";
            case "QUEEN_SIDE" -> "Work on queen-side space and timely pawn breaks instead of "
                    + "drifting into a passive position.";
            case "PAWN_ENDGAME" -> "Play king-and-pawn endgames and focus on opposition and "
                    + "outside passed pawns.";
            default -> "Review your last three losses and mark the first move where the "
                    + "position turned.";
        };
    }

    private List<String> drills(CoachInsightsResponse insights, List<CoachRadarMetric> weaknesses) {
        Set<String> drills = new LinkedHashSet<>();
        for (CoachRadarMetric weakness : weaknesses) {
            drills.add(drillFor(weakness.key()));
            if (drills.size() == 3) {
                break;
            }
        }
        drills.addAll(genericDrills());
        return new ArrayList<>(drills).stream().limit(3).toList();
    }

    private String drillFor(String axis) {
        return switch (axis) {
            case "OPENING" -> "Replay yesterday's opening and write a one-line plan for move 10 (10 min).";
            case "MIDDLEGAME" -> "Do a five-minute blunder check before every middlegame move in your next game.";
            case "ENDGAME" -> "Play three rook-and-pawn endgames against the engine (15 min).";
            case "TACTICS" -> "Solve ten puzzles on loose pieces and missed captures (10 min).";
            case "KING_SIDE" -> "Defend a king-side attack position for ten moves without moving a pawn (10 min).";
            case "QUEEN_SIDE" -> "Study one queen-side pawn structure and play the resulting position out (15 min).";
            case "PAWN_ENDGAME" -> "Play five king-and-pawn endgames to a conversion (15 min).";
            default -> "Review your highest-CPL game and mark the first turning point (10 min).";
        };
    }

    private List<String> genericDrills() {
        return List.of(
                "Review your highest-CPL game and mark the first move where the position turned (10 min).",
                "Before every middlegame move, check checks, captures and threats (5 min per game).",
                "Play one 10-minute game with one goal: finish development before move 10.");
    }

    private String prompt(CoachInsightsResponse insights) {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("date", insights.date());
        stats.put("games", insights.games());
        stats.put("flaggedMoves", insights.flaggedMoves());

        CoachDailySummary daily = insights.daily();
        if (daily != null) {
            stats.put("mistakes", daily.mistakes());
            stats.put("blunders", daily.blunders());
            stats.put("brilliantMoves", daily.brilliantMoves());
            stats.put("averageCentipawnLoss", daily.averageCentipawnLoss());
        }
        stats.put("radar", insights.radar().stream()
                .map(metric -> Map.<String, Object>of(
                        "axis", metric.key(),
                        "sharePercent", metric.value(),
                        "flaggedMoves", metric.count()))
                .toList());
        stats.put("phases", insights.phases().stream()
                .map((CoachPhaseInsight phase) -> Map.<String, Object>of(
                        "phase", phase.phase(),
                        "whiteFlagged", phase.white(),
                        "blackFlagged", phase.black()))
                .toList());
        stats.put("topPatterns", topCounts(insights.patterns()));
        stats.put("topPieces", topCounts(insights.pieces()));

        String json;
        try {
            json = mapper.writeValueAsString(stats);
        } catch (RuntimeException failure) {
            json = "{}";
        }
        return "Aggregate statistics JSON:\n" + json + "\n\n"
                + "Write the two- or three-sentence coaching note now.";
    }

    private List<Map<String, Object>> topCounts(List<CoachCount> counts) {
        return counts.stream()
                .limit(5)
                .map(count -> Map.<String, Object>of("key", count.key(), "count", count.count()))
                .toList();
    }
}
