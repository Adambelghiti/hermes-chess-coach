package com.hermeschesscoach.service;

import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MoveAnalysisServiceTest {

    private final MoveAnalysisService service =
            new MoveAnalysisService();

    @Test
    void shouldCalculateCentipawnLoss() {

        int loss = service.calculateCentipawnLoss(50, 120);

        assertEquals(170, loss);
    }

    @Test
    void shouldPreventNegativeLoss() {

        int loss = service.calculateCentipawnLoss(50, -80);

        assertEquals(0, loss);
    }

    @Test
    void shouldClassifyExcellentMove() {

        MoveClassification result = service.classifyMove(10);

        assertEquals(MoveClassification.EXCELLENT, result);
    }

    @Test
    void shouldClassifyMistake() {

        MoveClassification result = service.classifyMove(150);

        assertEquals(MoveClassification.MISTAKE, result);
    }

    @Test
    void shouldClassifyBlunder() {

        MoveClassification result = service.classifyMove(300);

        assertEquals(MoveClassification.BLUNDER, result);
    }
}