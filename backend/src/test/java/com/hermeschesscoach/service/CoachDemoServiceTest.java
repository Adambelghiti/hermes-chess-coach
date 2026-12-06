package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.CoachAccountInfo;
import com.hermeschesscoach.dto.CoachAccountsResponse;
import com.hermeschesscoach.dto.CoachBrilliant;
import com.hermeschesscoach.dto.CoachDailySummary;
import com.hermeschesscoach.dto.CoachInsightsResponse;
import com.hermeschesscoach.dto.CoachPuzzle;
import com.hermeschesscoach.dto.CoachWorstGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoachDemoServiceTest {

    private final CoachAccountService accounts = new CoachAccountService("alice,bob");

    @Test
    void leavesNamesUntouchedWhenTheDemoIsDisabled() {
        CoachDemoService demo = new CoachDemoService(false, accounts);

        assertEquals("alice", demo.maskAccount("alice"));
        assertEquals("bob", demo.maskOpponent("bob"));
        demo.requireWritable("Refresh");
    }

    @Test
    void masksOwnerAndOpponentNamesWithStableAliases() {
        CoachDemoService demo = new CoachDemoService(true, accounts);

        assertEquals("Player 1", demo.maskAccount("alice"));
        assertEquals("Player 1", demo.maskAccount("ALICE"));
        assertEquals("Player 2", demo.maskAccount("bob"));
        assertEquals("Player", demo.maskAccount("someone-else"));
        assertEquals("Opponent", demo.maskOpponent("carol"));
    }

    @Test
    void refusesEveryMutatingAction() {
        CoachDemoService demo = new CoachDemoService(true, accounts);

        assertThrows(CoachDemoReadOnlyException.class,
                () -> demo.requireWritable("Refresh"));
        assertThrows(CoachDemoReadOnlyException.class,
                () -> demo.requireWritable("Practice"));
    }

    @Test
    void masksTheAccountStripAndBrilliantGallery() {
        CoachDemoService demo = new CoachDemoService(true, accounts);
        CoachAccountsResponse source = new CoachAccountsResponse(true,
                List.of(new CoachAccountInfo("alice", 3, 5)),
                new com.hermeschesscoach.dto.CoachRefreshStatus("IDLE", 0, 0, null, null, null,
                        List.of("alice", "bob")));
        CoachBrilliant brilliant = new CoachBrilliant(
                "https://chess.com/game/1", "alice", "WHITE", "carol", 1500, "WIN",
                "2026-01-01T10:00:00Z", "blitz", 26, 51, "Nxf7", "g5f7", "before", "after",
                "g5f7", 200, null, 200, "Knight sacrifice");

        CoachAccountsResponse maskedAccounts = demo.accounts(source);
        assertEquals("Player 1", maskedAccounts.accounts().getFirst().username());
        assertEquals(List.of("Player 1", "Player 2"), maskedAccounts.refresh().accounts());
        CoachBrilliant masked = demo.brilliants(List.of(brilliant)).getFirst();
        assertEquals("Player 1", masked.account());
        assertEquals("Opponent", masked.opponent());
        assertEquals("Nxf7", masked.san());
        assertNull(masked.gameUrl(), "demo mode must not link to the original game");
    }

    @Test
    void masksPuzzleOwnersButKeepsThePosition() {
        CoachDemoService demo = new CoachDemoService(true, accounts);
        CoachPuzzle puzzle = new CoachPuzzle("p1", "https://chess.com/game/1", "alice", "WHITE",
                "carol", 1500, "2026-01-01T10:00:00Z", 11, 21, "fen", "h4", "h2h4",
                "BLUNDER", 320, "MIDDLEGAME", List.of("HANGING_PIECE"), null, 0, 0, 0, true);

        CoachPuzzle masked = demo.puzzles(
                new com.hermeschesscoach.dto.CoachPuzzlesResponse(List.of(puzzle), 1, 1))
                .puzzles().getFirst();

        assertEquals("Player 1", masked.account());
        assertEquals("Opponent", masked.opponent());
        assertEquals("fen", masked.fen());
        assertNull(masked.gameUrl(), "demo mode must not link to the original game");
    }

    @Test
    void masksTheWorstGameLinkAndAccount() {
        CoachDemoService demo = new CoachDemoService(true, accounts);
        CoachWorstGame worst = new CoachWorstGame(
                "https://chess.com/game/1", "alice", "WHITE", "carol", 1500, "LOSS",
                "2026-01-01T10:00:00Z", 40, 3, 55.5);
        CoachInsightsResponse report = new CoachInsightsResponse(
                List.of("alice", "bob"), "2026-01-01T11:00:00Z", "2026-01-01", 2, 4,
                null, null,
                new CoachDailySummary("2026-01-01", 2, 2, 1, 0, 55.5, worst),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), 30, List.of(), null);

        CoachWorstGame masked = demo.insights(report).daily().worstGame();

        assertEquals("Player 1", masked.account());
        assertEquals("Opponent", masked.opponent());
        assertNull(masked.url(), "demo mode must not link to the original game");
    }
}
