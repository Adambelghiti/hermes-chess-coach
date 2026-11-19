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

        assertTrue(result.brilliantDetails().brilliant());

        assertEquals(
                MoveClassification.EXCELLENT,
                analysis.classification()
        );

        assertEquals(
                analysis.centipawnLoss(),
                result.analysis().centipawnLoss()
        );
    }

    @Test
    void shouldSkipMultiPvWithoutSacrifice() throws Exception {

        when(sacrificeService.detectSacrifices(move))
                .thenReturn(List.of());

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, analysis, 10);

        assertEquals(
                MoveClassification.EXCELLENT,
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
                        "f3e5", 50, 500,
                        null, null, 550,
                        0.53, 0.22, 0.31,
                        MoveClassification.BLUNDER
                );

        AnalyzedMoveResponse result =
                service.analyzeAdvancedMove(move, blunder, 10);

        assertEquals(
                MoveClassification.BLUNDER,
                result.analysis().classification()
        );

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

        assertEquals(
                MoveClassification.EXCELLENT,
                result.analysis().classification()
        );

        assertFalse(result.brilliantDetails().brilliant());
        assertEquals(300, result.brilliantDetails().sacrificeValue());
    }
}