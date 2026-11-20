package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Square;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StaticExchangeServiceTest {

    private final StaticExchangeService service =
            new StaticExchangeService(
                    new MaterialEvaluationService()
            );

    @Test
    void shouldCaptureUndefendedPawn() throws Exception {

        String fen =
                "4k3/8/8/4p3/3P4/8/8/4K3 w - - 0 1";

        int gain = service.evaluateExchange(fen, Square.E5);

        assertEquals(100, gain);
    }

    @Test
    void shouldCaptureUndefendedKnight() throws Exception {

        String fen =
                "4k3/8/8/4n3/3P4/8/8/4K3 w - - 0 1";

        int gain = service.evaluateExchange(fen, Square.E5);

        assertEquals(300, gain);
    }

    @Test
    void shouldAvoidUnprofitableExchange() throws Exception {

        String fen =
                "4k3/8/3p4/4p3/8/8/8/4R1K1 w - - 0 1";

        int gain = service.evaluateExchange(fen, Square.E5);

        assertEquals(0, gain);
    }

    @Test
    void shouldCalculateProfitableExchange() throws Exception {

        String fen =
                "4k3/8/3p4/4q3/3P4/8/8/4K3 w - - 0 1";

        int gain = service.evaluateExchange(fen, Square.E5);

        assertEquals(800, gain);
    }
}
