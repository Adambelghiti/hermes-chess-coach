package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MoveCalibrationServiceTest {

    private final PgnParsingService pgnParsingService =
            mock(PgnParsingService.class);

    private final GameAnalysisService gameAnalysisService =
            mock(GameAnalysisService.class);

    private final AdvancedMoveAnalysisService advancedService =
            mock(AdvancedMoveAnalysisService.class);

    private final MoveCalibrationService service =
            new MoveCalibrationService(
                    pgnParsingService,
                    gameAnalysisService,
                    advancedService
            );

    private final PlayedMove move = new PlayedMove(
            1, 1, "WHITE", "Player",
            1500, "e2e4", "e4",
            "before-fen", "after-fen"
    );

    @Test
    void shouldAnalyzeSelectedMove() throws Exception {

        MoveAnalysisResponse analysis =
                new MoveAnalysisResponse(
                        "e2e4", 30, -30,
                        null, null, 0,
                        0.52, 0.52, 0.0,
                        MoveClassification.BEST
                );

        AnalyzedMoveResponse expected =
                new AnalyzedMoveResponse(move, analysis);

        when(pgnParsingService.getPlayedMoves("pgn"))
                .thenReturn(List.of(move));

        when(gameAnalysisService.analyzeMove(
                "before-fen", "after-fen", 12))
                .thenReturn(analysis);

        when(advancedService.analyzeAdvancedMove(
                move, analysis, 12))
                .thenReturn(expected);

        AnalyzedMoveResponse result =
                service.analyzePosition("pgn", 1, 12);

        assertEquals(expected, result);

        verify(gameAnalysisService).analyzeMove(
                "before-fen", "after-fen", 12
        );
    }

    @Test
    void shouldRejectInvalidMoveIndex() throws Exception {

        when(pgnParsingService.getPlayedMoves("pgn"))
                .thenReturn(List.of(move));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.analyzePosition("pgn", 0, 12)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.analyzePosition("pgn", 2, 12)
        );

        verifyNoInteractions(
                gameAnalysisService,
                advancedService
        );
    }
}