package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.List;

import static com.hermeschesscoach.service.RetainedOfferDetectionTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BrilliantRootComparisonTest {
    private final StockfishService engine = mock(StockfishService.class);
    private final ExpectedPointsService points = new ExpectedPointsService();
    private final BrilliantRootComparison comparison = new BrilliantRootComparison(engine);

    private MoveAnalysisResponse independent(int depth) {
        return new GameAnalysisService(engine, new MoveAnalysisService(), points).analyzeEvaluations(
                new StockfishEvaluationResponse("h5f7", depth == 15 ? 932 : 955, null, depth),
                new StockfishEvaluationResponse("g8e7", depth == 15 ? -769 : -998, null, depth));
    }

    private MultiPvResponse frame(int depth, List<String> roots, List<Integer> scores) {
        return new MultiPvResponse(roots.getFirst(), java.util.stream.IntStream.range(0, roots.size())
                .mapToObj(i -> new EngineLine(i + 1, depth, scores.get(i), null, List.of(roots.get(i)))).toList());
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 20})
    void auditedDisagreementUsesOneTargetedSearchAndOnlySameRootScores(int depth) throws Exception {
        var move = rfe1();
        var original = independent(depth);
        var initial = depth == 15
                ? frame(depth, List.of("a1d1", "h5f7", "c4b3"), List.of(977, 969, 861))
                : frame(depth, List.of("f1e1", "h5f7", "a1d1"), List.of(1025, 1002, 999));
        var selected = new java.util.ArrayList<>(initial.lines().stream().map(l -> l.moves().getFirst()).toList());
        if (!selected.contains(move.uci())) selected.add(move.uci());
        var roots = selected.stream().sorted().toList();
        int targetDepth = Math.min(20, depth + 2);
        // Controlled common-root evidence, not an assertion of any live-engine label.
        var ranked = new java.util.ArrayList<>(roots);
        ranked.remove(move.uci());
        ranked.addFirst(move.uci());
        var scores = java.util.stream.IntStream.range(0, ranked.size()).mapToObj(i -> 1000 - i * 10).toList();
        var target = frame(targetDepth, ranked, scores);
        when(engine.evaluateMultiPv(move.beforeFen(), depth, 3)).thenReturn(initial);
        when(engine.evaluateRootMoves(move.beforeFen(), targetDepth, roots)).thenReturn(target);

        var result = comparison.compare(move, original, depth);
        assertEquals(2, result.searches());
        assertEquals(targetDepth, result.depth());
        assertSame(target, result.alternatives());
        assertEquals(1000, result.quality().beforeEvaluation());
        assertEquals(-1000, result.quality().afterEvaluation());
        assertEquals(0.0, result.quality().expectedPointsLoss());
        assertEquals(points.calculateExpectedPoints(1000), result.quality().afterExpectedPoints());
        assertEquals(depth == 15 ? MoveClassification.GOOD : MoveClassification.BEST, original.classification());
        verify(engine).evaluateMultiPv(move.beforeFen(), depth, 3);
        verify(engine).evaluateRootMoves(move.beforeFen(), targetDepth, roots);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void targetedSetAlsoIncludesLegalIndependentBestWhenMissingFromMultiPv() throws Exception {
        var move = rfe1();
        var original = new GameAnalysisService(engine, new MoveAnalysisService(), points).analyzeEvaluations(
                new StockfishEvaluationResponse("f3d4", 932, null, 15),
                new StockfishEvaluationResponse("g8e7", -769, null, 15));
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenReturn(
                frame(15, List.of("a1d1", "h5f7", "c4b3"), List.of(977, 969, 861)));
        var selected = List.of("a1d1", "c4b3", "f1e1", "f3d4", "h5f7");
        when(engine.evaluateRootMoves(move.beforeFen(), 17, selected)).thenReturn(
                frame(17, List.of("f3d4", "a1d1", "h5f7", "f1e1", "c4b3"), List.of(1000, 990, 980, 970, 960)));
        var result = comparison.compare(move, original, 15);
        assertNotNull(result.quality());
        assertEquals("f3d4", result.quality().bestMove());
        assertEquals(-970, result.quality().afterEvaluation());
        verify(engine).evaluateRootMoves(move.beforeFen(), 17, selected);
    }

    @Test
    void agreeingIndependentAndRootScoresNeedNoResearch() throws Exception {
        var move = rfe1();
        var roots = frame(15, List.of("h5f7", "f1e1", "a1d1"), List.of(900, 890, 880));
        var original = new GameAnalysisService(engine, new MoveAnalysisService(), points).analyzeEvaluations(
                new StockfishEvaluationResponse("h5f7", 900, null, 15),
                new StockfishEvaluationResponse("g8e7", -890, null, 15));
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenReturn(roots);
        var result = comparison.compare(move, original, 15);
        assertEquals(1, result.searches());
        assertEquals(points.calculateExpectedPoints(900) - points.calculateExpectedPoints(890),
                result.quality().expectedPointsLoss());
        verify(engine).evaluateMultiPv(move.beforeFen(), 15, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void invalidInitialFrameIsInconclusiveWithoutRetry() throws Exception {
        var move = rfe1();
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3))
                .thenReturn(frame(14, List.of("h5f7", "f1e1", "a1d1"), List.of(900, 890, 880)));
        var result = comparison.compare(move, independent(15), 15);
        assertNull(result.quality());
        assertEquals(1, result.searches());
        verify(engine).evaluateMultiPv(move.beforeFen(), 15, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void incompleteTargetedFrameCannotFallBackToInitialEvidenceOrRetryAgain() throws Exception {
        var move = rfe1();
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenReturn(
                frame(15, List.of("a1d1", "h5f7", "c4b3"), List.of(977, 969, 861)));
        when(engine.evaluateRootMoves(eq(move.beforeFen()), eq(17), anyList())).thenReturn(
                frame(16, List.of("f1e1", "a1d1", "h5f7", "c4b3"), List.of(990, 980, 970, 860)));
        var result = comparison.compare(move, independent(15), 15);
        assertNull(result.quality());
        assertEquals(2, result.searches());
        verify(engine).evaluateMultiPv(move.beforeFen(), 15, 3);
        verify(engine).evaluateRootMoves(eq(move.beforeFen()), eq(17), anyList());
        verifyNoMoreInteractions(engine);
    }

    @Test
    void jobCancellationBetweenSearchesPropagatesAndPreventsTargetedWork() throws Exception {
        var move = rfe1();
        ReviewExecution execution = new ReviewExecution();
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenAnswer(call -> {
            execution.cancel();
            return frame(15, List.of("a1d1", "h5f7", "c4b3"), List.of(977, 969, 861));
        });
        try (ReviewExecution ignored = execution.attach()) {
            assertThrows(InterruptedException.class, () -> comparison.compare(move, independent(15), 15));
        }
        verify(engine).evaluateMultiPv(move.beforeFen(), 15, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void winningAlternativeGateIsNotRelaxedByConsistentComparison() throws Exception {
        var move = rfe1();
        when(engine.evaluateMultiPv(move.beforeFen(), 20, 3)).thenReturn(
                frame(20, List.of("f1e1", "h5f7", "a1d1"), List.of(1310, 1300, 1200)));
        when(engine.evaluateRootMoves(eq(move.beforeFen()), eq(20), anyList())).thenReturn(
                frame(20, List.of("f1e1", "h5f7", "a1d1"), List.of(1310, 1300, 1200)));
        var material = new MaterialEvaluationService();
        var advanced = new AdvancedMoveAnalysisService(engine,
                new SacrificeDetectionService(new StaticExchangeService(material), material),
                new BrilliantMoveService(points, material));
        var result = advanced.analyzeAdvancedMove(move, independent(20), 20);
        assertNotEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        assertEquals("An alternative move was already winning", result.brilliantDetails().reason());
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 20})
    void verifiedOfferCannotForceBrilliantWhenCommonRootQualityFails(int depth) throws Exception {
        var move = rfe1();
        var original = independent(depth);
        when(engine.evaluateMultiPv(move.beforeFen(), depth, 3)).thenReturn(
                frame(depth, List.of("a1d1", "h5f7", "f1e1"), List.of(950, 940, 900)));
        when(engine.evaluateRootMoves(eq(move.beforeFen()), eq(Math.min(20, depth + 2)), anyList())).thenReturn(
                frame(Math.min(20, depth + 2), List.of("a1d1", "h5f7", "f1e1"), List.of(940, 930, 500)));
        var material = new MaterialEvaluationService();
        var advanced = new AdvancedMoveAnalysisService(engine,
                new SacrificeDetectionService(new StaticExchangeService(material), material),
                new BrilliantMoveService(points, material));
        var result = advanced.analyzeAdvancedMove(move, original, depth);
        assertEquals(depth == 15 ? MoveClassification.GOOD : MoveClassification.EXCELLENT, result.analysis().classification());
        assertEquals("The move is not close enough to the best move", result.brilliantDetails().reason());
        assertEquals(original.beforeEvaluation(), result.analysis().beforeEvaluation());
        assertEquals(original.afterEvaluation(), result.analysis().afterEvaluation());
        assertEquals(original.centipawnLoss(), result.analysis().centipawnLoss());
        assertEquals(original.expectedPointsLoss(), result.analysis().expectedPointsLoss());
    }

    @Test
    void engineFailurePropagatesRatherThanProducingDefinitiveQuality() throws Exception {
        var move = rfe1();
        when(engine.evaluateMultiPv(move.beforeFen(), 15, 3)).thenThrow(new IOException("Unavailable"));
        assertThrows(IOException.class, () -> comparison.compare(move, independent(15), 15));
    }
}
