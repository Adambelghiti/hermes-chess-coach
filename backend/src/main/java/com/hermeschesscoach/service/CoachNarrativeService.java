package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachCount;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachFollowUpResponse;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachNarrativeResponse;
import com.hermeschesscoach.dto.CoachPhaseInsight;
import com.hermeschesscoach.dto.CoachRadarMetric;
import com.hermeschesscoach.dto.CoachSessionReport;
import com.hermeschesscoach.dto.CoachTrendPoint;
import com.hermeschesscoach.dto.CoachWeekComparison;
import com.hermeschesscoach.operations.CoachMetrics;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    private static final List<String> TOPICS = List.of(
            "openings", "middlegame", "endgame", "tactics", "time management",
            "training plan");

    private final CoachAiClient ai;
    private final CoachMetrics metrics;
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Autowired
    public CoachNarrativeService(CoachAiClient ai, CoachMetrics metrics) {
        this.ai = ai;
        this.metrics = metrics == null ? CoachMetrics.noop() : metrics;
    }

    public CoachNarrativeService(CoachAiClient ai) {
        this(ai, CoachMetrics.noop());
    }

    public CoachNarrativeResponse narrate(CoachInsightsResponse insights) {
        if (insights == null) {
            return new CoachNarrativeResponse(
                    null, "RULE_BASED", "No games to review",
                    "There is no analysed day yet. Refresh the coach after your next "
                            + "Chess.com session and I will build a training plan from the result.",
                    genericDrills(), Instant.now().toString(), null);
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
            } else {
                metrics.aiFailure();
            }
        }

        return new CoachNarrativeResponse(
                insights.date(),
                source,
                headline(insights, weakest),
                narrative,
                drills(weaknesses),
                Instant.now().toString(),
                weekComparison(insights));
    }

    /**
     * Answers a follow-up about the aggregate report. Free text is accepted but
     * only the known training topics produce an answer; anything else is
     * redirected to the allowed list. No usernames or game URLs are used.
     */
    public CoachFollowUpResponse followUp(CoachInsightsResponse insights, String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question is required");
        }
        String trimmed = question.trim();
        if (trimmed.length() > 200) {
            throw new IllegalArgumentException("question is too long");
        }
        if (insights == null) {
            return new CoachFollowUpResponse(trimmed,
                    "There is no analysed day yet. Refresh the coach after your next session "
                            + "and I will answer from the aggregate report.",
                    "RULE_BASED", TOPICS);
        }
        String topic = detectTopic(trimmed.toLowerCase(Locale.ROOT));
        if (topic == null) {
            return new CoachFollowUpResponse(trimmed,
                    "I can only answer questions about " + String.join(", ", TOPICS)
                            + ". Try asking about your worst phase or your training plan.",
                    "RULE_BASED", TOPICS);
        }
        return new CoachFollowUpResponse(trimmed, answerFor(topic, insights), "RULE_BASED", TOPICS);
    }

    private CoachWeekComparison weekComparison(CoachInsightsResponse insights) {
        List<CoachTrendPoint> trend = insights.trend();
        LocalDate to = LocalDate.parse(insights.date());
        LocalDate currentFrom = to.minusDays(6);
        LocalDate previousFrom = to.minusDays(13);
        LocalDate previousTo = to.minusDays(7);
        List<CoachTrendPoint> current = between(trend, currentFrom, to);
        List<CoachTrendPoint> previous = between(trend, previousFrom, previousTo);
        return new CoachWeekComparison(
                currentFrom.toString(),
                to.toString(),
                sum(current, CoachTrendPoint::games),
                sum(current, CoachTrendPoint::mistakes),
                sum(current, CoachTrendPoint::blunders),
                sum(current, CoachTrendPoint::brilliantMoves),
                weightedCpl(current),
                sum(previous, CoachTrendPoint::games),
                sum(previous, CoachTrendPoint::mistakes),
                sum(previous, CoachTrendPoint::blunders),
                weightedCpl(previous));
    }

    private static List<CoachTrendPoint> between(List<CoachTrendPoint> trend,
            LocalDate from, LocalDate to) {
        if (trend == null) {
            return List.of();
        }
        return trend.stream()
                .filter(point -> {
                    LocalDate day = LocalDate.parse(point.date());
                    return !day.isBefore(from) && !day.isAfter(to);
                })
                .toList();
    }

    private static int sum(List<CoachTrendPoint> points,
            java.util.function.ToIntFunction<CoachTrendPoint> value) {
        return points.stream().mapToInt(value).sum();
    }

    private static Double weightedCpl(List<CoachTrendPoint> points) {
        double weighted = 0;
        int moves = 0;
        for (CoachTrendPoint point : points) {
            if (point.averageCentipawnLoss() != null && point.moves() > 0) {
                weighted += point.averageCentipawnLoss() * point.moves();
                moves += point.moves();
            }
        }
        return moves == 0 ? null : Math.round(weighted / moves * 10.0) / 10.0;
    }

    private static String detectTopic(String question) {
        if (question.contains("opening")) return "openings";
        if (question.contains("middle")) return "middlegame";
        if (question.contains("endgame") || question.contains("end game")
                || question.contains("pawn ending")) return "endgame";
        if (question.contains("tactic") || question.contains("puzzle")
                || question.contains("blunder") || question.contains("missed")) return "tactics";
        if (question.contains("time") || question.contains("tilt")
                || question.contains("streak") || question.contains("session")) return "time management";
        if (question.contains("plan") || question.contains("train")
                || question.contains("drill") || question.contains("focus")) return "training plan";
        return null;
    }

    private String answerFor(String topic, CoachInsightsResponse insights) {
        return switch (topic) {
            case "openings" -> openingsAnswer(insights);
            case "middlegame" -> "Middlegame mistakes are " + share(insights, "MIDDLEGAME")
                    + "% of your flagged moves. Before every middlegame move, scan for loose pieces, "
                    + "checks and captures.";
            case "endgame" -> "Endgame mistakes are " + share(insights, "ENDGAME")
                    + "% of flagged moves, with pawn endgames at " + share(insights, "PAWN_ENDGAME")
                    + "%. Practise converting a small material edge with an active king.";
            case "tactics" -> "Tactics account for " + share(insights, "TACTICS")
                    + "% of your flagged moves. Short puzzles on loose pieces and missed captures "
                    + "are the fastest way to cut that number.";
            case "time management" -> timeAnswer(insights);
            case "training plan" -> "Your current plan: " + String.join(" ",
                    drills(insights.radar().stream()
                            .filter(metric -> metric.value() > 0)
                            .sorted(Comparator.comparingInt(CoachRadarMetric::value).reversed())
                            .toList()));
            default -> "Ask about your openings, middlegame, endgame, tactics, time management "
                    + "or training plan.";
        };
    }

    private String openingsAnswer(CoachInsightsResponse insights) {
        if (insights.repertoire().isEmpty()) {
            return "There is no opening data in this window yet. Play a few games and refresh "
                    + "the coach to see win rates by opening and colour.";
        }
        var mostPlayed = insights.repertoire().stream()
                .max(Comparator.comparingInt(report -> report.games()))
                .orElseThrow();
        var best = insights.repertoire().stream()
                .max(Comparator.comparingDouble(report -> report.winRate()))
                .orElse(mostPlayed);
        return "Your most-played line is " + mostPlayed.name() + " (" + mostPlayed.eco()
                + ") as " + mostPlayed.color().toLowerCase(Locale.ROOT) + ", with "
                + mostPlayed.games() + " games and a " + mostPlayed.winRate() + "% win rate. "
                + "Your best-scoring line is " + best.name() + " at " + best.winRate() + "%.";
    }

    private String timeAnswer(CoachInsightsResponse insights) {
        CoachSessionReport sessions = insights.sessions();
        if (sessions == null || sessions.timeClasses().isEmpty()) {
            return "There is no time-class data in this window yet. Play a few games and refresh "
                    + "the coach to compare bullet, blitz and rapid.";
        }
        var best = sessions.timeClasses().stream()
                .max(Comparator.comparingDouble(split -> split.winRate()))
                .orElseThrow();
        return sessions.insight() + " Your best time class is " + best.timeClass() + " at "
                + best.winRate() + "% win rate. Longest loss streak: "
                + sessions.longestLossStreak() + " games.";
    }

    private static int share(CoachInsightsResponse insights, String key) {
        return insights.radar().stream()
                .filter(metric -> key.equals(metric.key()))
                .mapToInt(CoachRadarMetric::value)
                .findFirst()
                .orElse(0);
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

    private List<String> drills(List<CoachRadarMetric> weaknesses) {
        return CoachDrillCatalog.forWeaknesses(weaknesses).stream()
                .map(CoachDrillCatalog.Drill::description)
                .toList();
    }

    private List<String> genericDrills() {
        return CoachDrillCatalog.genericDescriptions();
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
        stats.put("last7Days", weekComparison(insights));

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
