package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BrilliantMoveServiceTest {

    private final BrilliantMoveService service =
            new BrilliantMoveService(
                    new ExpectedPointsService(),
                    new MaterialEvaluationService()
            );

    private PlayedMove createMove(int rating) {

        return new PlayedMove(
                1, 1, "WHITE", "Player",
                rating, "f3e5", "Ne5",
                "4k3/8/3p4/8/8/5N2/8/4K3 w - - 0 1",
                "4k3/8/3p4/4N3/8/8/8/4K3 b - - 1 1"
        );
    }

    private MoveAnalysisResponse createAnalysis(
            double beforePoints,
            double afterPoints) {

        return new MoveAnalysisResponse(
                "f3e5",
                50,
                -50,
                null,
                null,
                0,
                beforePoints,
                afterPoints,
                Math.max(0.0, beforePoints - afterPoints),
                MoveClassification.EXCELLENT
        );
    }

    private List<SacrificeCandidate> createCandidates(
            int sacrificeValue) {

        return List.of(
                new SacrificeCandidate(
                        "E5",
                        "N",
                        300,
                        0,
                        sacrificeValue,
                        sacrificeValue,
                        true
                )
        );
    }

    private MultiPvResponse createAlternatives(
            int alternativeScore) {

        return new MultiPvResponse(
                "f3e5",
                List.of(
                        new EngineLine(
                                1, 15, Math.max(50, alternativeScore + 10), null,
                                List.of("f3e5")
                        ),
                        new EngineLine(
                                2, 15, alternativeScore, null,
                                List.of("f3g5")
                        )
                )
        );
    }

    @Test
    void shouldDetectBrilliantMove() {

        BrilliantMoveResponse result =
                service.evaluateBrilliantMove(
                        createMove(1500),
                        createAnalysis(0.53, 0.52),
                        createCandidates(300),
                        createAlternatives(0)
                );

        assertTrue(result.brilliant());
        assertEquals(300, result.sacrificeValue());
    }

    @Test
    void shouldRejectMoveWithoutSacrifice() {

        BrilliantMoveResponse result =
                service.evaluateBrilliantMove(
                        createMove(1500),
                        createAnalysis(0.53, 0.52),
                        List.of(),
                        createAlternatives(0)
                );

        assertFalse(result.brilliant());
    }

    @Test
    void shouldRejectInaccurateSacrifice() {

        BrilliantMoveResponse result =
                service.evaluateBrilliantMove(
                        createMove(1500),
                        createAnalysis(0.60, 0.50),
                        createCandidates(300),
                        createAlternatives(0)
                );

        assertFalse(result.brilliant());
    }

    @Test
    void shouldRejectSacrificeInLosingPosition() {

        BrilliantMoveResponse result =
                service.evaluateBrilliantMove(
                        createMove(1500),
                        createAnalysis(0.20, 0.20),
                        createCandidates(300),
                        createAlternatives(-600)
                );

        assertFalse(result.brilliant());
    }

    @Test
    void shouldRejectUnnecessarySacrifice() {

        BrilliantMoveResponse result =
                service.evaluateBrilliantMove(
                        createMove(1500),
                        createAnalysis(0.99, 0.98),
                        createCandidates(300),
                        createAlternatives(1500)
                );

        assertFalse(result.brilliant());
        assertEquals("An alternative move was already winning", result.reason());
    }

    @Test
    void shouldUseRatingBasedThreshold() {

        BrilliantMoveResponse beginner =
                service.evaluateBrilliantMove(
                        createMove(800),
                        createAnalysis(0.53, 0.52),
                        createCandidates(100),
                        createAlternatives(0)
                );

        BrilliantMoveResponse advanced =
                service.evaluateBrilliantMove(
                        createMove(2000),
                        createAnalysis(0.53, 0.52),
                        createCandidates(100),
                        createAlternatives(0)
                );

        assertTrue(beginner.brilliant());
        assertFalse(advanced.brilliant());
    }

    @Test
    void shouldRejectDuplicateAlternativeRoots() {
        MultiPvResponse duplicates = new MultiPvResponse("f3e5", List.of(
                new EngineLine(1, 15, 50, null, List.of("f3e5")),
                new EngineLine(2, 15, 40, null, List.of("f3e5"))));
        assertFalse(service.evaluateBrilliantMove(createMove(1500), createAnalysis(0.53, 0.52),
                createCandidates(300), duplicates).brilliant());
    }

    @Test
    void shouldRejectMissingAlternatives() {

        BrilliantMoveResponse result =
                service.evaluateBrilliantMove(
                        createMove(1500),
                        createAnalysis(0.53, 0.52),
                        createCandidates(300),
                        null
                );

        assertFalse(result.brilliant());
    }
}
