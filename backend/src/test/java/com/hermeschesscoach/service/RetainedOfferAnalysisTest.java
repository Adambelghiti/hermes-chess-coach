package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.hermeschesscoach.service.RetainedOfferDetectionTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RetainedOfferAnalysisTest {
    private final StockfishService stockfish = mock(StockfishService.class);
    private final ExpectedPointsService points = new ExpectedPointsService();
    private final MaterialEvaluationService material = new MaterialEvaluationService();
    private final SacrificeDetectionService sacrifices =
            new SacrificeDetectionService(new StaticExchangeService(material), material);
    private final AdvancedMoveAnalysisService advanced = new AdvancedMoveAnalysisService(
            stockfish, sacrifices, new BrilliantMoveService(points, material));
    private final GameAnalysisService analysis = new GameAnalysisService(stockfish, new MoveAnalysisService(), points);

    @Test
    void realCandidateAndBrilliantServicesAcceptRetainedOfferWhenQualityGatesPass() throws Exception {
        // Controlled engine scores isolate candidate integration; not a live-engine calibration claim.
        var move = rfe1();
        var quality = analysis.analyzeEvaluations(
                new StockfishEvaluationResponse("f1e1", 900, null, 12),
                new StockfishEvaluationResponse("f8e7", -900, null, 12));
        when(stockfish.evaluateMultiPv(move.beforeFen(), 12, 3)).thenReturn(new MultiPvResponse("f1e1", List.of(
                new EngineLine(1, 12, 900, null, List.of("f1e1", "f8e7")),
                new EngineLine(2, 12, 850, null, List.of("a1d1", "b8d7")),
                new EngineLine(3, 12, 840, null, List.of("h5f7", "c8d7")))));

        var result = advanced.analyzeAdvancedMove(move, quality, 12);
        assertEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        assertEquals(300, result.brilliantDetails().sacrificeValue());
        verify(stockfish).evaluateMultiPv(move.beforeFen(), 12, 3);
        verifyNoMoreInteractions(stockfish);
    }

    @Test
    void auditedDepth15DisagreementRequestsRootEvidenceButCannotUpgradeWithoutIt() throws Exception {
        var move = rfe1();
        assertEquals(1, sacrifices.detectSacrifices(move).size());
        var quality = analysis.analyzeEvaluations(
                new StockfishEvaluationResponse("h5f7", 932, null, 15),
                new StockfishEvaluationResponse("g8e7", -769, null, 15));
        var result = advanced.analyzeAdvancedMove(move, quality, 15);
        assertEquals(MoveClassification.GOOD, result.analysis().classification());
        assertNull(result.brilliantDetails());
        verify(stockfish).evaluateMultiPv(move.beforeFen(), 15, 3);
        verifyNoMoreInteractions(stockfish);
    }

    @Test
    void verifiedTacticCanRequestEvidenceEvenWhenIndependentAfterScoreLooksLosing() throws Exception {
        var move = rfe1();
        var quality = analysis.analyzeEvaluations(
                new StockfishEvaluationResponse("h5f7", 932, null, 15),
                new StockfishEvaluationResponse("g8e7", 100, null, 15));
        var result = advanced.analyzeAdvancedMove(move, quality, 15);
        assertEquals(quality.classification(), result.analysis().classification());
        assertNull(result.brilliantDetails());
        verify(stockfish).evaluateMultiPv(move.beforeFen(), 15, 3);
        verifyNoMoreInteractions(stockfish);
    }

    @Test
    void materialRegainCandidateIsBrilliantWhenOrdinaryQualityAndNetMaterialPass() throws Exception {
        var move = materialRegainMove();
        var candidates = sacrifices.detectSacrifices(move);
        assertEquals(1, candidates.size());
        assertEquals(200, candidates.getFirst().sacrificeValue());

        var quality = analysis.analyzeEvaluations(
                new StockfishEvaluationResponse("a2c1", 900, null, 12),
                new StockfishEvaluationResponse("h8g8", -900, null, 12));
        when(stockfish.evaluateMultiPv(move.beforeFen(), 12, 3)).thenReturn(new MultiPvResponse("a2c1", List.of(
                new EngineLine(1, 12, 900, null, List.of("a2c1", "h8g8")),
                new EngineLine(2, 12, 850, null, List.of("c4d5", "h8g8")),
                new EngineLine(3, 12, 840, null, List.of("b1c2", "h8g8")))));

        var result = advanced.analyzeAdvancedMove(move, quality, 12);

        assertEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        assertEquals(200, result.brilliantDetails().sacrificeValue());
        verify(stockfish).evaluateMultiPv(move.beforeFen(), 12, 3);
        verifyNoMoreInteractions(stockfish);
    }

    @Test
    void unrelatedMoveIsNotBrilliantEvenWithPerfectEngineQuality() throws Exception {
        var move = move(BEFORE, "a2a3");
        var quality = analysis.analyzeEvaluations(
                new StockfishEvaluationResponse("a2a3", 900, null, 12),
                new StockfishEvaluationResponse("g8e7", -900, null, 12));
        var result = advanced.analyzeAdvancedMove(move, quality, 12);
        assertNotEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        assertNull(result.brilliantDetails());
        verifyNoInteractions(stockfish);
    }
}
