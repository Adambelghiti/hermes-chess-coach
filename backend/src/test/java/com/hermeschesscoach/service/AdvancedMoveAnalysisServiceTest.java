
package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdvancedMoveAnalysisServiceTest {

    private final StockfishService stockfishService =
            mock(StockfishService.class);

    private final SacrificeDetectionService sacrificeService =
            mock(SacrificeDetectionService.class);

    private final BrilliantMoveService brilliantMoveService =
            mock(BrilliantMoveService.class);

    private final AdvancedMoveAnalysisService service =
            new AdvancedMoveAnalysisService(
                    stockfishService,
                    sacrificeService,
                    brilliantMoveService
            );

    private final PlayedMove move = new PlayedMove(
            1, 1, "WHITE", "Player",
            1500, "f3e5", "Ne5",
            "before-fen", "after-fen"
    );

    private final MoveAnalysisResponse analysis =
            new MoveAnalysisResponse(
                    "f3e5",
                    50,
                    -50,
                    null,
                    null,
                    0,
                    0.53,
                    0.52,
                    0.01,
                    MoveClassification.EXCELLENT
            );

    private final List<SacrificeCandidate> candidates =
            List.of(new SacrificeCandidate(
                    "E5", "N", 300,
                    0, 300, 300, true
            ));

    private final MultiPvResponse alternatives =
            new MultiPvResponse(
                    "f3e5",
                    List.of(
                            new EngineLine(
                                    1, 10, 50, null,
                                    List.of("f3e5")
                            ),
                            new EngineLine(
                                    2, 10, 0, null,
                                    List.of("f3g5")
                            )
                    )
            );

    @Test
    void shouldUpgradeBrilliantMove() throws Exception {

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(candidates);

        when(stockfishService.evaluateMultiPv(
                move.beforeFen(), 10, 3))
                .thenReturn(alternatives);

        when(brilliantMoveService.evaluateBrilliantMove(
                move, analysis, candidates, alternatives))
                .thenReturn(new BrilliantMoveResponse(
                        true,
                        "Sound material sacrifice",
                        300
                ));

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, analysis, 10);

        assertEquals(
                MoveClassification.BRILLIANT,
                result.analysis().classification()
        );

        assertNotNull(result.brilliantDetails());
        assertTrue(result.brilliantDetails().brilliant());

        assertEquals(
                300,
                result.brilliantDetails().sacrificeValue()
        );

        // Original analysis must remain unchanged.
        assertEquals(
                MoveClassification.EXCELLENT,
                analysis.classification()
        );

        assertEquals(
                analysis.centipawnLoss(),
                result.analysis().centipawnLoss()
        );

        verify(brilliantMoveService).evaluateBrilliantMove(
                move, analysis, candidates, alternatives
        );
    }

    @Test
    void shouldSkipMultiPvWithoutSacrifice() throws Exception {

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(List.of());

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, analysis, 10);

        // The played move matches the engine's preferred move.
        assertEquals(
                MoveClassification.BEST,
                result.analysis().classification()
        );

        assertNull(result.brilliantDetails());

        verify(stockfishService, never())
                .evaluateMultiPv(
                        anyString(), anyInt(), anyInt()
                );

        verifyNoInteractions(brilliantMoveService);
    }

    @Test
    void shouldSkipSacrificeDetectionForBlunder()
            throws Exception {

        MoveAnalysisResponse blunder =
                new MoveAnalysisResponse(
                        "f3e5",
                        50,
                        500,
                        null,
                        null,
                        550,
                        0.53,
                        0.22,
                        0.31,
                        MoveClassification.BLUNDER
                );

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, blunder, 10);

        // Matching the engine's move must not override a blunder.
        assertEquals(
                MoveClassification.BLUNDER,
                result.analysis().classification()
        );

        assertNull(result.brilliantDetails());

        verifyNoInteractions(
                sacrificeService,
                stockfishService,
                brilliantMoveService
        );
    }

    @Test
    void shouldPreserveClassificationWhenSacrificeIsRejected()
            throws Exception {

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(candidates);

        when(stockfishService.evaluateMultiPv(
                move.beforeFen(), 10, 3))
                .thenReturn(alternatives);

        when(brilliantMoveService.evaluateBrilliantMove(
                move, analysis, candidates, alternatives))
                .thenReturn(new BrilliantMoveResponse(
                        false,
                        "An alternative move was already winning",
                        300
                ));

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, analysis, 10);

        // Rejected brilliant, but still the engine's best move.
        assertEquals(
                MoveClassification.BEST,
                result.analysis().classification()
        );

        assertNotNull(result.brilliantDetails());
        assertFalse(result.brilliantDetails().brilliant());

        assertEquals(
                300,
                result.brilliantDetails().sacrificeValue()
        );

        verify(brilliantMoveService).evaluateBrilliantMove(
                move, analysis, candidates, alternatives
        );
    }

    @Test
    void shouldClassifyEngineTopMoveAsBest() throws Exception {

        MoveAnalysisResponse topMoveAnalysis =
                new MoveAnalysisResponse(
                        move.uci(),
                        50,
                        -50,
                        null,
                        null,
                        0,
                        0.53,
                        0.52,
                        0.01,
                        MoveClassification.EXCELLENT
                );

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(List.of());

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(
                        move, topMoveAnalysis, 10
                );

        assertEquals(
                MoveClassification.BEST,
                result.analysis().classification()
        );

        assertEquals(
                topMoveAnalysis.expectedPointsLoss(),
                result.analysis().expectedPointsLoss()
        );

        assertNull(result.brilliantDetails());
    }

    @Test
    void shouldRejectFalseBestClassification() throws Exception {

        MoveAnalysisResponse falseBest =
                new MoveAnalysisResponse(
                        "f3g5",
                        50,
                        -50,
                        null,
                        null,
                        0,
                        0.53,
                        0.52,
                        0.01,
                        MoveClassification.BEST
                );

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(List.of());

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(
                        move, falseBest, 10
                );

        // Played move f3e5 differs from engine move f3g5.
        assertEquals(
                MoveClassification.EXCELLENT,
                result.analysis().classification()
        );

        assertNull(result.brilliantDetails());
    }

    @Test
    void shouldPreserveMistakeEvenWhenEngineMoveMatches()
            throws Exception {

        MoveAnalysisResponse mistake =
                new MoveAnalysisResponse(
                        move.uci(),
                        100,
                        200,
                        null,
                        null,
                        300,
                        0.56,
                        0.30,
                        0.26,
                        MoveClassification.MISTAKE
                );

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, mistake, 10);

        assertEquals(
                MoveClassification.MISTAKE,
                result.analysis().classification()
        );

        verifyNoInteractions(
                sacrificeService,
                stockfishService,
                brilliantMoveService
        );
    }

    @Test
    void shouldNotUpgradeExcellentMoveWithHighCentipawnLoss()
            throws Exception {

        MoveAnalysisResponse highLoss =
                new MoveAnalysisResponse(
                        move.uci(),
                        50,
                        -50,
                        null,
                        null,
                        75,
                        0.53,
                        0.52,
                        0.01,
                        MoveClassification.EXCELLENT
                );

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(List.of());

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, highLoss, 10);

        assertEquals(
                MoveClassification.EXCELLENT,
                result.analysis().classification()
        );

        verify(stockfishService, never())
                .evaluateMultiPv(
                        anyString(), anyInt(), anyInt()
                );
    }
}
