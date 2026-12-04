package com.hermeschesscoach.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the previous-day refresh once per day. The cron expression and zone are
 * environment-only, so a browser cannot change when the coach runs.
 */
@Component
@ConditionalOnProperty(name = "coach.schedule.enabled", havingValue = "true",
        matchIfMissing = true)
public class CoachScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(CoachScheduler.class);

    private final CoachAccountService accounts;
    private final CoachIngestionService ingestion;

    public CoachScheduler(CoachAccountService accounts, CoachIngestionService ingestion) {
        this.accounts = accounts;
        this.ingestion = ingestion;
    }

    @Scheduled(cron = "${coach.schedule.cron:0 0 8 * * *}", zone = "${coach.time-zone:UTC}")
    public void runDailyRefresh() {
        if (!accounts.configured()) {
            LOG.info("Skipping the scheduled coach refresh: COACH_ACCOUNTS is not configured");
            return;
        }
        try {
            ingestion.start();
        } catch (RuntimeException failure) {
            // A failed scheduled run is reported through the refresh status.
            LOG.warn("Scheduled coach refresh could not start ({})",
                    failure.getClass().getSimpleName());
        }
    }
}
