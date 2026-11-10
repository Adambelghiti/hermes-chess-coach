package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ChessReplayServiceTest {

    @Test
    void shouldReplayMoves() throws Exception {

        ChessReplayService service= new ChessReplayService();

        String fen= service.replayMoves(
                "1. e4 e5 2. Nf3 Nc6"
        );

        assertEquals(
                "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
                fen
        );
    }
}
