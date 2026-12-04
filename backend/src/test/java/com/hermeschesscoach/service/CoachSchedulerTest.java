package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachRefreshStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CoachSchedulerTest {

    private final CoachAccountService accounts = mock(CoachAccountService.class);
    private final CoachIngestionService ingestion = mock(CoachIngestionService.class);

    @Test
    void shouldStartTheDailyRefreshWhenAccountsAreConfigured() {
        when(accounts.configured()).thenReturn(true);
        when(ingestion.start()).thenReturn(CoachRefreshStatus.idle(List.of("alice")));
        CoachScheduler scheduler = new CoachScheduler(accounts, ingestion);

        scheduler.runDailyRefresh();

        verify(ingestion).start();
    }

    @Test
    void shouldSkipTheDailyRefreshWhenNoAccountsAreConfigured() {
        when(accounts.configured()).thenReturn(false);
        CoachScheduler scheduler = new CoachScheduler(accounts, ingestion);

        scheduler.runDailyRefresh();

        verify(ingestion, never()).start();
    }

    @Test
    void shouldNotLetARefreshFailureEscapeTheScheduler() {
        when(accounts.configured()).thenReturn(true);
        when(ingestion.start()).thenThrow(new IllegalStateException("already running"));
        CoachScheduler scheduler = new CoachScheduler(accounts, ingestion);

        scheduler.runDailyRefresh();

        verify(ingestion).start();
    }
}
