package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.MultiPvResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static com.hermeschesscoach.service.RetainedOfferDetectionTest.BEFORE;
import static com.hermeschesscoach.service.RetainedOfferDetectionTest.materialRegainMove;
import static com.hermeschesscoach.service.RetainedOfferDetectionTest.move;
import static com.hermeschesscoach.service.RetainedOfferDetectionTest.rfe1;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TargetedVerificationTest {

    private static final int REQUESTED_DEPTH = 12;
    private static final int VERIFICATION_DEPTH = 18;

    private final StockfishService engine = mock(StockfishService.class);
    private final MaterialEvaluationService material = new MaterialEvaluationService();
    private final SacrificeDetectionService sacrifices =
            new SacrificeDetectionService(new StaticExchangeService(material), material);
    private final ExpectedPointsService points = new ExpectedPointsService();
    private final BrilliantMoveService brilliant = new BrilliantMoveService(points, material);
    private final AdvancedMoveAnalysisService service = new AdvancedMoveAnalysisService(
            engine, sacrifices, brilliant, VERIFICATION_DEPTH);

    private MoveAnalysisResponse independent(PlayedMove move, int centipawns) {
        return new GameAnalysisService(engine, new MoveAnalysisService(), points)
                .analyzeEvaluations(
                        new StockfishEvaluationResponse(move.uci(), centipawns, null, REQUESTED_DEPTH),
                        new StockfishEvaluationResponse("h8g8", -centipawns, null, REQUESTED_DEPTH));
    }

    private MultiPvResponse frame(PlayedMove move, int depth, List<Integer> scores) {
        List<String> legal = new ArrayList<>(RootMoveValidation.legalRoots(move.beforeFen()));
        legal.remove(move.uci());
        legal.addFirst(move.uci());
        List<String> roots = legal.subList(0, 3);

        return new MultiPvResponse(
                roots.getFirst(),
                IntStream.range(0, roots.size())
                        .mapToObj(index -> new EngineLine(
                                index + 1, depth, scores.get(index), null, List.of(roots.get(index))))
                        .toList());
    }

    @Test
    void materialRegainCandidateIsVerifiedAtTargetedDepth() throws Exception {
        PlayedMove move = materialRegainMove();
        MoveAnalysisResponse analysis = independent(move, 500);

        when(engine.evaluateMultiPv(move.beforeFen(), VERIFICATION_DEPTH, 3))
                .thenReturn(frame(move, VERIFICATION_DEPTH, List.of(500, 400, 300)));

        var result = service.analyzeAdvancedMove(move, analysis, REQUESTED_DEPTH);

        assertEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        assertEquals(200, result.brilliantDetails().sacrificeValue());
        verify(engine).evaluateMultiPv(move.beforeFen(), VERIFICATION_DEPTH, 3);
        verify(engine, never()).evaluateMultiPv(move.beforeFen(), REQUESTED_DEPTH, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void matingCandidateIsVerifiedAtTargetedDepth() throws Exception {
        PlayedMove move = rfe1();
        MoveAnalysisResponse analysis = independent(move, 500);

        when(engine.evaluateMultiPv(move.beforeFen(), VERIFICATION_DEPTH, 3))
                .thenReturn(frame(move, VERIFICATION_DEPTH, List.of(500, 400, 300)));

        var result = service.analyzeAdvancedMove(move, analysis, REQUESTED_DEPTH);

        assertEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        verify(engine).evaluateMultiPv(move.beforeFen(), VERIFICATION_DEPTH, 3);
        verify(engine, never()).evaluateMultiPv(move.beforeFen(), REQUESTED_DEPTH, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void incompleteTargetedEvidenceFallsBackToRequestedDepthForMaterialCandidate() throws Exception {
        PlayedMove move = materialRegainMove();
        MoveAnalysisResponse analysis = independent(move, 500);

        when(engine.evaluateMultiPv(move.beforeFen(), VERIFICATION_DEPTH, 3))
                .thenReturn(frame(move, VERIFICATION_DEPTH - 1, List.of(500, 400, 300)));
        when(engine.evaluateMultiPv(move.beforeFen(), REQUESTED_DEPTH, 3))
                .thenReturn(frame(move, REQUESTED_DEPTH, List.of(500, 400, 300)));

        var result = service.analyzeAdvancedMove(move, analysis, REQUESTED_DEPTH);

        assertEquals(MoveClassification.BRILLIANT, result.analysis().classification());
        verify(engine).evaluateMultiPv(move.beforeFen(), VERIFICATION_DEPTH, 3);
        verify(engine).evaluateMultiPv(move.beforeFen(), REQUESTED_DEPTH, 3);
        verifyNoMoreInteractions(engine);
    }

    @Test
    void nonSacrificeMoveDoesNotStartTargetedVerification() throws Exception {
        PlayedMove move = move(BEFORE, "a2a3");
        MoveAnalysisResponse analysis = independent(move, 500);

        var result = service.analyzeAdvancedMove(move, analysis, REQUESTED_DEPTH);

        assertEquals(analysis.classification(), result.analysis().classification());
        verifyNoInteractions(engine);
    }
}
