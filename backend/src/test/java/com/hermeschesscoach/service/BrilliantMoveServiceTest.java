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

    private PlayedMove captureMove() {
        return new PlayedMove(
                1, 1, "WHITE", "Player", 1500, "e4d5", "exd5",
                "4k3/8/8/3p4/4P3/8/8/4K3 w - - 0 1",
                "4k3/8/8/3P4/8/8/8/4K3 b - - 0 1"
        );
    }

    private MoveAnalysisResponse captureAnalysis() {
        return new MoveAnalysisResponse(
                "e4d5", 50, -50, null, null, 0,
                0.53, 0.52, 0.01, MoveClassification.EXCELLENT
        );
    }

    private MultiPvResponse captureAlternatives() {
        return new MultiPvResponse("e4d5", List.of(
                new EngineLine(1, 15, 50, null, List.of("e4d5")),
                new EngineLine(2, 15, 0, null, List.of("e4e5"))
        ));
    }

    @Test
    void multipleSimultaneousOffersUseLargestSingleOfferNotTheirSum() {
        var candidates = List.of(
                new SacrificeCandidate("D4", "Q", 900, 0, 900, 900, true),
                new SacrificeCandidate("E4", "R", 500, 0, 500, 500, true)
        );

        BrilliantMoveResponse result = service.evaluateBrilliantMove(
                createMove(1500), createAnalysis(0.53, 0.52), candidates, createAlternatives(0));

        assertTrue(result.brilliant());
        assertEquals(900, result.sacrificeValue(),
                "Only one offered piece can be captured, so offers are not summed");
    }

    @Test
    void immediateGainIsSubtractedOnceFromTheLargestOffer() {
        var candidates = List.of(
                new SacrificeCandidate("D4", "Q", 900, 0, 900, 900, true),
                new SacrificeCandidate("E4", "R", 500, 0, 500, 500, true)
        );

        BrilliantMoveResponse result = service.evaluateBrilliantMove(
                captureMove(), captureAnalysis(), candidates, captureAlternatives());

        assertTrue(result.brilliant());
        assertEquals(800, result.sacrificeValue(),
                "900 largest offer minus the 100 pawn captured by the played move");
    }

    @Test
    void candidateSacrificeValueIsAlreadyNetOfMaterialRegain() {
        var candidates = List.of(
                new SacrificeCandidate("C4", "B", 300, 300, 300, 200, false)
        );

        BrilliantMoveResponse result = service.evaluateBrilliantMove(
                createMove(1500), createAnalysis(0.53, 0.52), candidates, createAlternatives(0));

        assertTrue(result.brilliant());
        assertEquals(200, result.sacrificeValue(),
                "Material regain is already deducted when the candidate is built");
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
