package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Policy controls with legal positions and controlled engine scores, not Chess.com accuracy data. */
class BrilliantPolicyCalibrationTest {
    private final MaterialEvaluationService material = new MaterialEvaluationService();
    private final SacrificeDetectionService sacrifices = new SacrificeDetectionService(new StaticExchangeService(material), material);
    private final BrilliantMoveService service = new BrilliantMoveService(new ExpectedPointsService(), material);

    private MoveAnalysisResponse quality(PlayedMove move, double before, double after) {
        return new MoveAnalysisResponse(move.uci(), 50, -50, null, null, 0, before, after,
                Math.max(0.0, before - after), MoveClassification.EXCELLENT);
    }

    private MultiPvResponse roots(List<String> moves, List<Integer> scores) {
        return new MultiPvResponse(moves.getFirst(), java.util.stream.IntStream.range(0, moves.size())
                .mapToObj(i -> new EngineLine(i + 1, 15, scores.get(i), null, List.of(moves.get(i)))).toList());
    }

    @Test
    void completedRootScoresVetoOptimisticIndependentQualityForSeeCandidate() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        var candidates = sacrifices.detectSacrifices(move);
        assertEquals(1, candidates.size());
        assertEquals(200, candidates.getFirst().sacrificeValue());
        var result = service.evaluateBrilliantMove(move, quality(move, 0.53, 0.53), candidates,
                roots(List.of("f1f4", "f1f3", "f1f5"), List.of(50, 40, -800)));
        assertFalse(result.brilliant(), "Losing played-root evidence cannot certify an optimistic independent search");
    }

    @Test
    void nearBestRootCanStillBeTooLosingToQualify() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        assertFalse(service.evaluateBrilliantMove(move, quality(move, 0.53, 0.53), sacrifices.detectSacrifices(move),
                roots(List.of("f1f5", "f1f4", "f1f3"), List.of(-800, -810, -820))).brilliant());
    }

    @Test
    void seeRootVetoPreservesOrdinaryClassificationAndAddsNoTargetedSearch() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        var independent = quality(move, 0.53, 0.53);
        StockfishService engine = mock(StockfishService.class);
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenReturn(
                roots(List.of("f1f4", "f1f3", "f1f5"), List.of(50, 40, -800)));
        var result = new AdvancedMoveAnalysisService(engine, sacrifices, service).analyzeAdvancedMove(move, independent, 15);
        assertEquals(MoveClassification.BEST, result.analysis().classification(), "Keep existing ordinary BEST normalization");
        assertFalse(result.brilliantDetails().brilliant());
        assertEquals(independent.expectedPointsLoss(), result.analysis().expectedPointsLoss());
        verify(engine).evaluateMultiPv(move.beforeFen(), 15, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void missingPlayedRootCannotCertifySeeCandidate() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        var result = service.evaluateBrilliantMove(move, quality(move, 0.53, 0.53), sacrifices.detectSacrifices(move),
                roots(List.of("f1f4", "f1f3", "f1f2"), List.of(50, 40, 30)));
        assertFalse(result.brilliant());
    }

    @Test
    void nonFiniteIndependentQualityCannotCertifyAnOffer() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        var invalid = new MoveAnalysisResponse(move.uci(), 50, -50, null, null, 0,
                Double.NaN, Double.NaN, Double.NaN, MoveClassification.EXCELLENT);
        assertFalse(service.evaluateBrilliantMove(move, invalid, sacrifices.detectSacrifices(move),
                roots(List.of("f1f5", "f1f4", "f1f3"), List.of(50, 40, 30))).brilliant());
    }

    @Test
    void directQueenOfferHasLegalAcceptanceAndSmotheredMate() throws Exception {
        var move = BrilliantPolicyFixtures.direct();
        var board = RetainedOfferDetectionTest.board(move.afterFen());
        RetainedOfferDetectionTest.play(board, "f8g8");
        RetainedOfferDetectionTest.play(board, "h6f7");
        assertTrue(board.isKingAttacked());
        assertTrue(board.legalMoves().isEmpty());
        var candidates = sacrifices.detectSacrifices(move);
        var queen = candidates.stream().filter(c -> c.square().equals("G8")).findFirst().orElseThrow();
        assertTrue(queen.movedPiece());
        assertEquals(0, queen.beforeRisk());
        assertEquals(700, queen.afterRisk());
        assertTrue(queen.retainedOfferEvidence().isEmpty());
        var mateRoots = new MultiPvResponse(move.uci(), List.of(
                new EngineLine(1, 15, null, 2, List.of(move.uci(), "f8g8", "h6f7")),
                new EngineLine(2, 15, 0, null, List.of("e6f7")),
                new EngineLine(3, 15, -10, null, List.of("e6f5"))));
        assertTrue(service.evaluateBrilliantMove(move, quality(move, 1, 1), candidates, mateRoots).brilliant());
    }

    @Test
    void indirectClearanceOffersAnotherPieceAndPermitsOffSquareMate() throws Exception {
        var move = BrilliantPolicyFixtures.indirect();
        var candidates = sacrifices.detectSacrifices(move);
        var bishop = candidates.stream().filter(c -> c.square().equals("C4")).findFirst().orElseThrow();
        assertFalse(bishop.movedPiece());
        assertEquals(0, bishop.beforeRisk());
        assertEquals(300, bishop.afterRisk());
        var board = RetainedOfferDetectionTest.board(move.afterFen());
        RetainedOfferDetectionTest.play(board, "c8c4");
        RetainedOfferDetectionTest.play(board, "f2f8");
        assertTrue(board.isKingAttacked());
        assertTrue(board.legalMoves().isEmpty());
        assertTrue(service.evaluateBrilliantMove(move, quality(move, 0.60, 0.60), candidates,
                roots(List.of("c5e6", "c5d3", "c5b3"), List.of(160, 150, 140))).brilliant());
    }

    @Test
    void knightForPawnOfferOnAnAlreadyThreatenedSquareUsesTheFullDestinationRisk()
            throws Exception {
        // Adam_Rise vs mantisshrimpp: 26.Nxf7 was a Chess.com brilliant. The
        // knight on g5 was already attacked by h6, so subtracting beforeRisk
        // undercounted the offer, and then subtracting the captured pawn again
        // reduced it to zero.
        PlayedMove move = new PlayedMove(51, 26, "WHITE", "Adam_Rise", 919,
                "g5f7", "Nxf7",
                "r5k1/5pp1/4p1np/2qpP1NQ/2b5/P6R/5PPP/2R3K1 w - - 0 26",
                "r5k1/5Np1/4p1np/2qpP2Q/2b5/P6R/5PPP/2R3K1 b - - 0 26");
        var candidates = sacrifices.detectSacrifices(move);
        var knight = candidates.stream()
                .filter(candidate -> candidate.square().equals("F7"))
                .findFirst()
                .orElseThrow();
        assertTrue(knight.movedPiece());
        assertEquals(300, knight.afterRisk());

        var result = service.evaluateBrilliantMove(move, quality(move, 0.9, 0.9), candidates,
                roots(List.of("g5f7", "g5e6", "g5h7"), List.of(200, 100, 90)));
        assertTrue(result.brilliant(), result.reason());
        assertEquals(200, result.sacrificeValue(),
                "knight for pawn, even though the knight was already attacked on g5");
    }

    @Test
    void unsoundOfferIsRejectedDespiteLargeSeeSacrifice() throws Exception {
        var move = BrilliantPolicyFixtures.unsound();
        var candidates = sacrifices.detectSacrifices(move);
        assertEquals(900, candidates.getFirst().sacrificeValue());
        assertFalse(service.evaluateBrilliantMove(move, quality(move, 0.7, 0.1), candidates,
                roots(List.of("e6f5", "e6f7", "e6g8"), List.of(100, 90, -800))).brilliant());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 800, 999, 1000, 1599, 1600, 2400})
    void realExchangeOfferUsesNetMaterialAndRatingBands(int rating) throws Exception {
        var move = BrilliantPolicyFixtures.exchange(rating);
        var candidates = sacrifices.detectSacrifices(move);
        var result = service.evaluateBrilliantMove(move, quality(move, 0.53, 0.53), candidates,
                roots(List.of("f1f5", "f1f4", "f1f3"), List.of(50, 40, 30)));
        assertEquals(100, result.sacrificeValue(), "200 SEE gain minus the immediate 100 pawn gain");
        assertEquals(rating < 1000, result.brilliant());
    }

    @Test
    void unknownRatingUsesConservativeThreshold() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(null);
        assertFalse(service.evaluateBrilliantMove(move, quality(move, 0.53, 0.53), sacrifices.detectSacrifices(move),
                roots(List.of("f1f5", "f1f4", "f1f3"), List.of(50, 40, 30))).brilliant());
    }

    @ParameterizedTest
    @ValueSource(ints = {1177, 1178, 1500})
    void alternativeWinningThresholdIsNotRelaxed(int alternativeCp) throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        var result = service.evaluateBrilliantMove(move, quality(move, 0.99, 0.99), sacrifices.detectSacrifices(move),
                roots(List.of("f1f5", "f1f4", "f1f3"), List.of(1600, alternativeCp, 1100)));
        assertEquals(alternativeCp < 1178, result.brilliant());
        if (!result.brilliant()) assertEquals("An alternative move was already winning", result.reason());
    }

    @Test
    void qualityThresholdBoundariesRemainInclusiveAndFailClosedOutsideRange() throws Exception {
        var move = BrilliantPolicyFixtures.exchange(800);
        var candidates = sacrifices.detectSacrifices(move);
        var alternatives = roots(List.of("f1f5", "f1f4", "f1f3"), List.of(0, -10, -20));
        var exact = new MoveAnalysisResponse(move.uci(), 0, 0, null, null, 0,
                0.52, 0.5, 0.02, MoveClassification.GOOD);
        assertTrue(service.evaluateBrilliantMove(move, exact, candidates, alternatives).brilliant());
        var outside = new MoveAnalysisResponse(move.uci(), 0, 0, null, null, 0,
                0.52, 0.5, Math.nextUp(0.02), MoveClassification.GOOD);
        assertFalse(service.evaluateBrilliantMove(move, outside, candidates, alternatives).brilliant());
        var nearEqual = roots(List.of("f1f5", "f1f4", "f1f3"), List.of(-80, -90, -100));
        assertTrue(service.evaluateBrilliantMove(move, quality(move, 0.45, 0.45), candidates, nearEqual).brilliant());
        assertFalse(service.evaluateBrilliantMove(move, quality(move, 0.45, Math.nextDown(0.45)), candidates, nearEqual).brilliant());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void classificationPriorityUsesVerifiedQualityButPreservesOrdinaryLosses(boolean sound) throws Exception {
        var move = RetainedOfferDetectionTest.rfe1();
        StockfishService engine = mock(StockfishService.class);
        var independent = new GameAnalysisService(engine, new MoveAnalysisService(), new ExpectedPointsService())
                .analyzeEvaluations(new StockfishEvaluationResponse("h5f7", 932, null, 15),
                        new StockfishEvaluationResponse("g8e7", 100, null, 15));
        assertEquals(MoveClassification.BLUNDER, independent.classification());
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenReturn(
                roots(List.of("f1e1", "a1d1", "h5f7"), List.of(900, 890, 880)));
        var target = new MultiPvResponse(sound ? "f1e1" : "a1d1", List.of(
                new EngineLine(1, 17, 900, null, List.of(sound ? "f1e1" : "a1d1")),
                new EngineLine(2, 17, 890, null, List.of("h5f7")),
                new EngineLine(3, 17, sound ? 880 : -800, null, List.of(sound ? "a1d1" : "f1e1"))));
        when(engine.evaluateRootMoves(eq(move.beforeFen()), eq(17), anyList())).thenReturn(target);
        var result = new AdvancedMoveAnalysisService(engine, sacrifices, service).analyzeAdvancedMove(move, independent, 15);
        assertEquals(sound ? MoveClassification.BRILLIANT : MoveClassification.BLUNDER, result.analysis().classification());
        assertEquals(independent.expectedPointsLoss(), result.analysis().expectedPointsLoss());
        assertEquals(independent.centipawnLoss(), result.analysis().centipawnLoss());
        verify(engine).evaluateMultiPv(move.beforeFen(), 15, 3);
        verify(engine).evaluateRootMoves(eq(move.beforeFen()), eq(17), anyList());
        verifyNoMoreInteractions(engine);
    }
}
