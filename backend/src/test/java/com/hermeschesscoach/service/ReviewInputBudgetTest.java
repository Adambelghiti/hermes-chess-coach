package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReviewInputBudgetTest {
    @Test void limitsExpandedReviewHistoryEvenWhenPgnTextFitsByteQuota() throws Exception {
        var parser = new PgnParsingService(new ChessPositionService());
        StringBuilder pgn = new StringBuilder("[Result \"*\"]\n\n");
        for (int i = 0; i < 128; i++) pgn.append(2 * i + 1).append(". Nf3 Nf6 ").append(2 * i + 2).append(". Ng1 Ng8 ");
        assertEquals(512, parser.getPlayedMoves(pgn + " *").size());
        String oversizedHistory = pgn + "257. Nf3 *";
        assertTrue(oversizedHistory.length() < 10000);
        assertThrows(InvalidPgnException.class, () -> parser.getPlayedMoves(oversizedHistory));
    }
}
