package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.MaterialEvaluationResponse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MaterialEvaluationServiceTest {

    private final MaterialEvaluationService service =
            new MaterialEvaluationService();

    private static final String START_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    @Test
    void shouldEvaluateStartingPosition() {

        MaterialEvaluationResponse result =
                service.evaluateMaterial(START_FEN);

        assertEquals(3900, result.whiteMaterial());
        assertEquals(3900, result.blackMaterial());
        assertEquals(0, result.balance());
    }

    @Test
    void shouldReturnCorrectPieceValues() {

        assertEquals(100, service.getPieceValue('p'));
        assertEquals(300, service.getPieceValue('N'));
        assertEquals(300, service.getPieceValue('b'));
        assertEquals(500, service.getPieceValue('R'));
        assertEquals(900, service.getPieceValue('q'));
        assertEquals(0, service.getPieceValue('K'));
    }

    @Test
    void shouldEvaluateMaterialAfterCapture() {

        // Position after 1. e4 d5 2. exd5.
        String fen =
                "rnbqkbnr/ppp1pppp/8/3P4/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 2";

        MaterialEvaluationResponse result =
                service.evaluateMaterial(fen);

        assertEquals(3900, result.whiteMaterial());
        assertEquals(3800, result.blackMaterial());
        assertEquals(100, result.balance());
    }

    @Test
    void shouldCalculateMaterialLoss() {

        // Position before 2. exd5.
        String beforeFen =
                "rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 2";

        // Position after 2. exd5.
        String afterFen =
                "rnbqkbnr/ppp1pppp/8/3P4/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 2";

        assertEquals(
                100,
                service.calculateMaterialLoss(
                        beforeFen, afterFen, "BLACK"
                )
        );

        assertEquals(
                0,
                service.calculateMaterialLoss(
                        beforeFen, afterFen, "WHITE"
                )
        );
    }
}