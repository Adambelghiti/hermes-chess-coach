package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.hermeschesscoach.dto.PracticeGameResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeGameServiceTest {

    private final PracticeGameService service = new PracticeGameService(
            (fen, depth) -> {
                Board board = new Board();
                board.loadFromFen(fen);
                String best = board.legalMoves().getFirst().toString();
                // The starting position favours White; after a move it is Black
                // to move, so this creates a large loss for White.
                int score = fen.contains(" w ") ? 20 : 800;
                return new StockfishEvaluationResponse(best, score, null, 12);
            },
            new GameAnalysisService(null, new MoveAnalysisService(), new ExpectedPointsService()),
            12);

    @Test
    void shouldStartAWhiteGameWithThePlayerToMove() {
        PracticeGameResponse game = service.start(1200, "white");

        assertNotNull(game.id());
        assertEquals("WHITE", game.playerColor());
        assertEquals("WHITE", game.turn());
        assertEquals("ACTIVE", game.status());
        assertTrue(game.moves().isEmpty());
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", game.fen());
    }

    @Test
    void shouldClassifyThePlayerMoveAndLetTheEngineReply() {
        PracticeGameResponse started = service.start(1200, "white");

        PracticeGameResponse played = service.play(started.id(), "e2e4");

        assertEquals(2, played.moves().size());
        assertEquals("e2e4", played.moves().get(0).uci());
        assertEquals("WHITE", played.moves().get(0).color());
        assertEquals(MoveClassification.BLUNDER.name(), played.moves().get(0).classification());
        assertEquals("BLACK", played.moves().get(1).color());
        assertEquals("WHITE", played.turn());
        assertNotNull(played.moves().get(1).uci());
    }

    @Test
    void shouldRejectIllegalMovesAndMovesOutOfTurn() {
        PracticeGameResponse started = service.start(1200, "white");

        assertThrows(IllegalArgumentException.class, () -> service.play(started.id(), "e2e5"));

        PracticeGameResponse played = service.play(started.id(), "e2e4");
        assertThrows(IllegalArgumentException.class, () -> service.play(played.id(), "e7e5"));
    }

    @Test
    void shouldResignAndReportTheWinner() {
        PracticeGameResponse started = service.start(1200, "white");

        PracticeGameResponse resigned = service.resign(started.id());

        assertEquals("RESIGNED", resigned.status());
        assertEquals("BLACK_WINS", resigned.result());
        assertThrows(IllegalArgumentException.class, () -> service.play(started.id(), "e2e4"));
    }

    @Test
    void shouldRejectUnknownGamesAndInvalidSettings() {
        assertThrows(java.util.NoSuchElementException.class, () -> service.get("missing"));
        assertThrows(IllegalArgumentException.class, () -> service.start(100, "white"));
        assertThrows(IllegalArgumentException.class, () -> service.start(1200, "green"));
    }

    @Test
    void shouldWeakenTheEngineForLowerRatings() {
        assertTrue(service.depthForRating(600) < service.depthForRating(1200));
        assertTrue(service.depthForRating(1200) < service.depthForRating(2000));
        assertEquals(12, service.depthForRating(2800));
    }

    @Test
    void shouldKeepPracticeGamesPrivateToTheirOwner() {
        PracticeGameResponse started = service.start("alice", 1200, "white");

        assertEquals(started.id(), service.get("alice", started.id()).id());
        assertThrows(java.util.NoSuchElementException.class,
                () -> service.get("bob", started.id()));
        assertThrows(java.util.NoSuchElementException.class,
                () -> service.play("bob", started.id(), "e2e4"));
        assertThrows(java.util.NoSuchElementException.class,
                () -> service.resign("bob", started.id()));
    }
}
