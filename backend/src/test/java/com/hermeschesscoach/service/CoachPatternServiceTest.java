package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoachPatternServiceTest {

    private final CoachPatternService service = new CoachPatternService(
            new StaticExchangeService(new MaterialEvaluationService()));

    @Test
    void shouldDetectAHangingPieceAfterTheMove() {
        // White queen h1 -> h5, where the black rook on h8 can take it.
        List<String> patterns = service.detect(
                "4k2r/8/8/8/8/8/4P3/4K2Q w - - 0 1",
                "4k2r/8/8/7Q/8/8/4P3/4K3 b - - 1 1",
                "h1h5", "QUEEN", 30);

        assertTrue(patterns.contains("HANGING_PIECE"), patterns.toString());
    }

    @Test
    void shouldDetectAMissedCapture() {
        // White could take the undefended queen on h8 with Rh1xh8 but plays Ke1-e2.
        List<String> patterns = service.detect(
                "4k2q/8/8/8/8/8/8/4K2R w - - 0 1",
                "4k2q/8/8/8/8/8/8/4K2R b - - 1 1",
                "e1e2", "KING", 30);

        assertTrue(patterns.contains("MISSED_CAPTURE"), patterns.toString());
    }

    @Test
    void shouldFlagAnEarlyQueenMove() {
        List<String> patterns = service.detect(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNB1KBNR b KQkq - 1 1",
                "d1h5", "QUEEN", 4);

        assertTrue(patterns.contains("QUEEN_EARLY"), patterns.toString());
        assertEquals(List.of("QUEEN_EARLY"), patterns);
    }

    @Test
    void shouldReturnAnEmptyListWhenNoPatternApplies() {
        List<String> patterns = service.detect(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
                "e2e4", "PAWN", 30);

        assertTrue(patterns.isEmpty(), patterns.toString());
    }
}
