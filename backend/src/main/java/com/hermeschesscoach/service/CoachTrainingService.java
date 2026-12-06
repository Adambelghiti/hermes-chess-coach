package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachRadarMetric;
import com.hermeschesscoach.dto.CoachTrainingDrill;
import com.hermeschesscoach.dto.CoachTrainingPlan;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachTrainingFile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tracks the daily training plan. Drills come from the same catalogue as the
 * narrative, completions are persisted per drill id, and the next day's radar
 * shows whether practising that axis actually moved the needle.
 */
@Service
public class CoachTrainingService {

    private final CoachInsightsService insights;
    private final CoachTrainingStore training;
    private final CoachStore datasets;
    private final CoachAccountService accounts;
    private final Clock clock;
    private final ZoneId zone;

    @Autowired
    public CoachTrainingService(
            CoachInsightsService insights,
            CoachTrainingStore training,
            CoachStore datasets,
            CoachAccountService accounts,
            @Value("${coach.time-zone:UTC}") String timeZone) {
        this(insights, training, datasets, accounts, Clock.systemUTC(), ZoneId.of(timeZone));
    }

    CoachTrainingService(
            CoachInsightsService insights,
            CoachTrainingStore training,
            CoachStore datasets,
            CoachAccountService accounts,
            Clock clock,
            ZoneId zone) {
        this.insights = insights;
        this.training = training;
        this.datasets = datasets;
        this.accounts = accounts;
        this.clock = clock;
        this.zone = zone;
    }

    public CoachTrainingPlan plan(LocalDate date, Integer minRating, Integer maxRating) {
        return plan(CoachOwner.DEFAULT, date, minRating, maxRating);
    }

    public CoachTrainingPlan plan(String owner, LocalDate date, Integer minRating,
            Integer maxRating) {
        String normalized = CoachOwner.normalize(owner);
        return plan(normalized, datasets.load(normalized), accounts.accounts(), date,
                minRating, maxRating);
    }

    public CoachTrainingPlan complete(LocalDate date, String drillId,
            Integer minRating, Integer maxRating) {
        return complete(CoachOwner.DEFAULT, date, drillId, minRating, maxRating);
    }

    public CoachTrainingPlan complete(String owner, LocalDate date, String drillId,
            Integer minRating, Integer maxRating) {
        String normalized = CoachOwner.normalize(owner);
        return complete(normalized, datasets.load(normalized), accounts.accounts(), date,
                drillId, minRating, maxRating);
    }

    public CoachTrainingPlan plan(CoachDataset dataset, List<String> coachedAccounts,
            LocalDate requestedDate, Integer minRating, Integer maxRating) {
        return plan(CoachOwner.DEFAULT, dataset, coachedAccounts, requestedDate,
                minRating, maxRating);
    }

    public CoachTrainingPlan plan(String owner, CoachDataset dataset,
            List<String> coachedAccounts, LocalDate requestedDate,
            Integer minRating, Integer maxRating) {
        String normalized = CoachOwner.normalize(owner);
        LocalDate date = resolve(requestedDate);
        CoachInsightsResponse report = insights.build(
                dataset, coachedAccounts, minRating, maxRating, date, 30);
        List<CoachDrillCatalog.Drill> catalogue = CoachDrillCatalog.forWeaknesses(report.radar());

        CoachInsightsResponse nextDay = insights.build(
                dataset, coachedAccounts, minRating, maxRating, date.plusDays(1), 30);
        Map<String, Integer> currentShares = shares(report.radar());
        Map<String, Integer> nextShares = nextDay.games() == 0 ? Map.of() : shares(nextDay.radar());

        Map<String, List<String>> completions = training.load(normalized).completions();
        Set<LocalDate> activeDays = new LinkedHashSet<>();
        List<CoachTrainingDrill> drills = new ArrayList<>();
        int completedToday = 0;
        for (CoachDrillCatalog.Drill drill : catalogue) {
            Set<LocalDate> days = days(completions.get(drill.id()));
            activeDays.addAll(days);
            boolean doneToday = days.contains(date);
            if (doneToday) {
                completedToday++;
            }
            drills.add(new CoachTrainingDrill(
                    drill.id(),
                    drill.axis(),
                    drill.label(),
                    drill.description(),
                    doneToday,
                    days.size(),
                    streak(days, date),
                    share(currentShares, drill.axis()),
                    share(nextShares, drill.axis())));
        }

        return new CoachTrainingPlan(
                date.toString(),
                drills,
                completedToday,
                streak(activeDays, date),
                longestStreak(activeDays));
    }

    public CoachTrainingPlan complete(CoachDataset dataset, List<String> coachedAccounts,
            LocalDate requestedDate, String drillId, Integer minRating, Integer maxRating) {
        return complete(CoachOwner.DEFAULT, dataset, coachedAccounts, requestedDate, drillId,
                minRating, maxRating);
    }

    public CoachTrainingPlan complete(String owner, CoachDataset dataset,
            List<String> coachedAccounts, LocalDate requestedDate, String drillId,
            Integer minRating, Integer maxRating) {
        String normalized = CoachOwner.normalize(owner);
        if (!CoachDrillCatalog.isKnown(drillId)) {
            throw new IllegalArgumentException("Unknown training drill");
        }
        LocalDate date = resolve(requestedDate);
        CoachTrainingFile stored = training.load(normalized);
        Map<String, List<String>> completions = new LinkedHashMap<>();
        stored.completions().forEach((key, value) -> completions.put(key, new ArrayList<>(value)));

        List<String> days = completions.computeIfAbsent(drillId, key -> new ArrayList<>());
        String isoDate = date.toString();
        if (!days.contains(isoDate)) {
            days.add(isoDate);
            Collections.sort(days);
            training.save(normalized, new CoachTrainingFile(completions));
        }
        return plan(normalized, dataset, coachedAccounts, date, minRating, maxRating);
    }

    private LocalDate resolve(LocalDate requested) {
        return requested == null
                ? LocalDate.now(clock.withZone(zone)).minusDays(1)
                : requested;
    }

    private static Map<String, Integer> shares(List<CoachRadarMetric> radar) {
        return radar.stream().collect(Collectors.toMap(
                CoachRadarMetric::key, CoachRadarMetric::value, (first, second) -> first));
    }

    private static Double share(Map<String, Integer> shares, String axis) {
        if (axis == null) {
            return null;
        }
        Integer value = shares.get(axis);
        return value == null ? null : value.doubleValue();
    }

    private static Set<LocalDate> days(List<String> isoDates) {
        if (isoDates == null) {
            return Set.of();
        }
        return isoDates.stream()
                .map(CoachTrainingService::parse)
                .filter(day -> day != null)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static LocalDate parse(String value) {
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    /**
     * Consecutive completed days ending today. If today is not done yet the run
     * ending yesterday still counts, so the streak does not drop to zero at midnight.
     */
    static int streak(Set<LocalDate> days, LocalDate today) {
        if (days == null || days.isEmpty()) {
            return 0;
        }
        LocalDate cursor = days.contains(today) ? today : today.minusDays(1);
        int streak = 0;
        while (days.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        return streak;
    }

    static int longestStreak(Set<LocalDate> days) {
        if (days == null || days.isEmpty()) {
            return 0;
        }
        int longest = 0;
        for (LocalDate day : days) {
            if (days.contains(day.minusDays(1))) {
                continue;
            }
            int run = 0;
            LocalDate cursor = day;
            while (days.contains(cursor)) {
                run++;
                cursor = cursor.plusDays(1);
            }
            longest = Math.max(longest, run);
        }
        return longest;
    }
}
