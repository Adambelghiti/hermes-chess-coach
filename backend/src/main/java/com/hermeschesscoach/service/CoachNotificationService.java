package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachRadarMetric;
import com.hermeschesscoach.dto.CoachWorstGame;
import com.hermeschesscoach.model.CoachDataset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * Builds and delivers the short daily summary. Notifications are best-effort:
 * a broken Discord hook must never fail a completed refresh.
 */
@Service
public class CoachNotificationService {

    private static final Logger LOG = LoggerFactory.getLogger(CoachNotificationService.class);

    private final CoachInsightsService insights;
    private final List<CoachNotificationChannel> channels;

    public CoachNotificationService(CoachInsightsService insights,
            List<CoachNotificationChannel> channels) {
        this.insights = insights;
        this.channels = channels == null ? List.of() : List.copyOf(channels);
    }

    @EventListener
    public void onRefreshCompleted(CoachRefreshCompletedEvent event) {
        if (event.status() != null && "SUCCEEDED".equals(event.status().state())) {
            notify(event.dataset(), event.date());
        }
    }

    public void notify(CoachDataset dataset, LocalDate date) {
        if (channels.isEmpty()) {
            return;
        }
        CoachInsightsResponse report = insights.build(dataset, List.of(), null, null, date);
        String summary = summary(report);
        for (CoachNotificationChannel channel : channels) {
            try {
                channel.send(summary);
            } catch (RuntimeException failure) {
                LOG.warn("Coach notification via {} failed ({})",
                        channel.name(), failure.getClass().getSimpleName());
            }
        }
    }

    public List<CoachNotificationChannel> channels() {
        return channels;
    }

    static String summary(CoachInsightsResponse report) {
        CoachDailySummary daily = report.daily();
        int games = daily == null ? 0 : daily.games();
        int mistakes = daily == null ? 0 : daily.mistakes();
        int blunders = daily == null ? 0 : daily.blunders();
        int brilliants = daily == null ? 0 : daily.brilliantMoves();

        StringBuilder text = new StringBuilder();
        text.append("Hermes Chess Coach — ").append(report.date()).append('\n');
        text.append("Games: ").append(games)
                .append(" · Mistakes: ").append(mistakes)
                .append(" · Blunders: ").append(blunders)
                .append(" · Brilliants: ").append(brilliants);

        if (daily != null && daily.averageCentipawnLoss() != null) {
            text.append("\nAverage CPL: ").append(daily.averageCentipawnLoss());
        }
        text.append('\n').append(worstGame(daily == null ? null : daily.worstGame()));
        text.append('\n').append(topWeakness(report.radar()));
        return text.toString();
    }

    private static String worstGame(CoachWorstGame worst) {
        if (worst == null) {
            return "Worst game: none";
        }
        return "Worst game: " + worst.averageCentipawnLoss() + " CPL vs "
                + (worst.opponent() == null || worst.opponent().isBlank()
                        ? "opponent" : worst.opponent())
                + " (" + (worst.opponentRating() == null ? "unrated" : worst.opponentRating()) + "), "
                + worst.blunders() + (worst.blunders() == 1 ? " blunder" : " blunders");
    }

    private static String topWeakness(List<CoachRadarMetric> radar) {
        return radar.stream()
                .filter(metric -> metric.value() > 0)
                .max(java.util.Comparator.comparingInt(CoachRadarMetric::value))
                .map(metric -> "Top weakness: " + metric.label() + " (" + metric.value() + "%)")
                .orElse("Top weakness: no flagged moves");
    }
}
