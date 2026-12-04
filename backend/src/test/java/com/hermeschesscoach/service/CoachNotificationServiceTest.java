package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachRefreshStatus;
import com.hermeschesscoach.model.CoachDataset;
import com.hermeschesscoach.model.CoachFlaggedMove;
import com.hermeschesscoach.model.CoachGameRecord;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachNotificationServiceTest {

    private final CoachInsightsService insights = new CoachInsightsService(
            Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC), ZoneOffset.UTC);

    @Test
    void shouldSendAShortSummaryToEveryConfiguredChannel() {
        CapturingChannel discord = new CapturingChannel("discord");
        CapturingChannel telegram = new CapturingChannel("telegram");
        CoachNotificationService service = new CoachNotificationService(
                insights, List.of(discord, telegram));

        service.notify(dataset(), LocalDate.of(2026, 1, 1));

        assertEquals(1, discord.messages.size());
        assertEquals(1, telegram.messages.size());
        String text = discord.messages.getFirst();
        assertTrue(text.contains("2026-01-01"), text);
        assertTrue(text.contains("Games: 1"), text);
        assertTrue(text.contains("Blunders: 2"), text);
        assertTrue(text.contains("Brilliants: 1"), text);
        assertTrue(text.contains("Worst game"), text);
        assertTrue(text.contains("Top weakness: Opening"), text);
    }

    @Test
    void shouldKeepDeliveringWhenOneChannelFails() {
        CapturingChannel broken = new CapturingChannel("discord");
        broken.fail = true;
        CapturingChannel working = new CapturingChannel("telegram");
        CoachNotificationService service = new CoachNotificationService(
                insights, List.of(broken, working));

        service.notify(dataset(), LocalDate.of(2026, 1, 1));

        assertEquals(1, working.messages.size());
    }

    @Test
    void shouldDoNothingWhenNoChannelIsConfigured() {
        CoachNotificationService service = new CoachNotificationService(insights, List.of());

        service.notify(dataset(), LocalDate.of(2026, 1, 1));

        assertTrue(service.channels().isEmpty());
    }

    private static CoachDataset dataset() {
        CoachFlaggedMove opening = new CoachFlaggedMove(
                3, 2, "WHITE", "Qh5", "d1h5", "before", "after", "BLUNDER", 320,
                "OPENING", "QUEEN", "h5", List.of("QUEEN_EARLY"));
        CoachFlaggedMove middlegame = new CoachFlaggedMove(
                21, 11, "WHITE", "Nf3", "g1f3", "before", "after", "BLUNDER", 250,
                "OPENING", "KNIGHT", "f3", List.of("HANGING_PIECE"));
        CoachGameRecord game = new CoachGameRecord(
                "https://www.chess.com/game/live/1", "alice", "WHITE", 1500, "bob", "win",
                "2026-01-01T10:00:00Z", "C20", "King's Pawn Game", 40,
                List.of(opening, middlegame), 1, 60.0,
                CoachGameRecord.CURRENT_METRICS_VERSION);
        return new CoachDataset("2026-01-02T00:00:00Z", List.of(game));
    }

    private static final class CapturingChannel implements CoachNotificationChannel {
        private final String name;
        private final List<String> messages = new ArrayList<>();
        private boolean fail;

        private CapturingChannel(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public void send(String message) {
            if (fail) {
                throw new IllegalStateException("channel down");
            }
            messages.add(message);
        }
    }
}
