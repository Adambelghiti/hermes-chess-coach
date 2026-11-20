package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.SacrificeCandidate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SacrificeDetectionServiceTest {

    private final MaterialEvaluationService materialService =
            new MaterialEvaluationService();

    private final StaticExchangeService exchangeService =
            new StaticExchangeService(materialService);

    private final SacrificeDetectionService service =
            new SacrificeDetectionService(
                    exchangeService,
                    materialService
            );

    @Test
    void shouldDetectKnightSacrifice() throws Exception {

        PlayedMove move = new PlayedMove(
                1, 1, "WHITE", "Player",
                1500, "f3e5", "Ne5",
                "4k3/8/3p4/8/8/5N2/8/4K3 w - - 0 1",
                "4k3/8/3p4/4N3/8/8/8/4K3 b - - 1 1"
        );

        List<SacrificeCandidate> candidates =
                service.detectSacrifices(move);

        assertEquals(1, candidates.size());

        SacrificeCandidate candidate =
                candidates.getFirst();

        assertEquals("E5", candidate.square());
        assertEquals(300, candidate.pieceValue());
        assertEquals(0, candidate.beforeRisk());
        assertEquals(300, candidate.afterRisk());
        assertEquals(300, candidate.sacrificeValue());
        assertTrue(candidate.movedPiece());
    }

    @Test
    void shouldNotDetectSacrificeForSafeMove() throws Exception {

        PlayedMove move = new PlayedMove(
                1, 1, "WHITE", "Player",
                1500, "e2e4", "e4",
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
        );

        assertTrue(service.detectSacrifices(move).isEmpty());
    }

    @Test
    void shouldDetectIndirectSacrifice() throws Exception {

        PlayedMove move = new PlayedMove(
                1, 1, "WHITE", "Player",
                1500, "d4f3", "Nf3",
                "3rk3/8/8/8/3N4/8/8/3QK3 w - - 0 1",
                "3rk3/8/8/8/8/5N2/8/3QK3 b - - 1 1"
        );

        List<SacrificeCandidate> candidates =
                service.detectSacrifices(move);

        SacrificeCandidate queen = candidates.stream()
                .filter(candidate -> candidate.square().equals("D1"))
                .findFirst()
                .orElseThrow();

        assertFalse(queen.movedPiece());
        assertEquals(0, queen.beforeRisk());
        assertEquals(400, queen.afterRisk());
        assertEquals(400, queen.sacrificeValue());
    }

    @Test
    void shouldIgnoreExistingMaterialThreat() throws Exception {

        PlayedMove move = new PlayedMove(
                1, 1, "WHITE", "Player",
                1500, "a2a3", "a3",
                "4k3/8/3p4/4N3/8/8/P7/4K3 w - - 0 1",
                "4k3/8/3p4/4N3/8/P7/8/4K3 b - - 0 1"
        );

        List<SacrificeCandidate> candidates =
                service.detectSacrifices(move);

        assertTrue(candidates.isEmpty());
    }
}
