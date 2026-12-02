package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.RetainedOfferEvidence;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RetainedOfferDetectionTest {
    static final String BEFORE =
            "rnbk1bnr/pp4p1/2p2p1p/2qP3Q/2B2B2/2N2N2/PP3PPP/R4RK1 w - - 1 13";
    // A retained bishop offer with no mate, but a new safe Rxa7 regain after Qxc4.
    static final String MATERIAL_REGAIN_BEFORE =
            "7k/p7/8/8/2Bq4/8/N7/RK6 w - - 0 1";
    // A moved knight offer: ...Bxd5 vacates e4 and opens Re8#.
    static final String MOVED_OFFER_BEFORE =
            "6k1/5ppp/8/8/1p2b3/2N5/8/K3R3 w - - 0 1";
    private final MaterialEvaluationService material = new MaterialEvaluationService();
    private final StaticExchangeService exchange = new StaticExchangeService(material);
    private final SacrificeDetectionService service = new SacrificeDetectionService(exchange, material);

    static PlayedMove rfe1() throws Exception {
        // Standalone fixture: never reads or changes examples/calibration/.
        String pgn = """
                [Result "*"]

                1. e4 e5 2. d4 exd4 3. c3 dxc3 4. Bc4 Qe7 5. Nxc3 Qb4
                6. Qd5 Qe7 7. Nf3 c6 8. Qe5 h6 9. O-O f6 10. Qh5+ Kd8
                11. Bf4 d5 12. exd5 Qc5 13. Rfe1 *
                """;
        return new PgnParsingService(new ChessPositionService()).getPlayedMoves(pgn).get(24);
    }

    static Board board(String fen) {
        Board board = new Board();
        board.loadFromFen(fen);
        return board;
    }

    static void play(Board board, String uci) {
        Move legal = board.legalMoves().stream()
                .filter(move -> move.toString().equals(uci)).findFirst().orElseThrow();
        assertTrue(board.doMove(legal, true));
    }

    static PlayedMove move(String fen, String uci) {
        Board board = board(fen);
        String color = board.getSideToMove().name();
        play(board, uci);
        return new PlayedMove(25, 13, color, "Player", null, uci, uci, fen, board.getFen());
    }

    static PlayedMove materialRegainMove() {
        return move(MATERIAL_REGAIN_BEFORE, "a2c1");
    }

    static PlayedMove movedOffer() {
        return move(MOVED_OFFER_BEFORE, "c3d5");
    }

    @Test
    void rfe1RetainsBishopOfferWithNewOffSquareMateDespiteUnchangedSee() throws Exception {
        PlayedMove move = rfe1();
        assertEquals(25, move.ply());
        assertEquals("f1e1", move.uci());
        assertEquals(BEFORE, move.beforeFen());

        String opponentBefore = BEFORE.replace(" w ", " b ");
        assertEquals(300, exchange.evaluateExchange(opponentBefore, Square.C4));
        assertEquals(300, exchange.evaluateExchange(move.afterFen(), Square.C4));

        Board acceptance = board(move.afterFen());
        play(acceptance, "c5c4");
        assertEquals(Piece.BLACK_QUEEN, acceptance.getPiece(Square.C4));
        play(acceptance, "h5e8");
        assertTrue(acceptance.isKingAttacked());
        assertTrue(acceptance.legalMoves().isEmpty(), "Qe8 must be mate, not just check");

        var candidates = service.detectSacrifices(move);
        assertEquals(1, candidates.size());
        var bishop = candidates.getFirst();
        assertEquals("C4", bishop.square());
        assertEquals(300, bishop.beforeRisk());
        assertEquals(300, bishop.afterRisk());
        assertEquals(300, bishop.sacrificeValue());
        assertFalse(bishop.movedPiece());
        assertEquals(List.of(new RetainedOfferEvidence("c5c4", "h5e8")), bishop.retainedOfferEvidence());
    }

    @Test
    void queenCaptureOnH5IsBlockedImmediatelyAfterRfe1() throws Exception {
        PlayedMove move = rfe1();
        Board after = board(move.afterFen());
        assertEquals(Piece.WHITE_PAWN, after.getPiece(Square.D5));
        assertFalse(after.legalMoves().stream().anyMatch(m -> m.toString().equals("c5h5")));
        assertTrue(service.detectSacrifices(move).stream().noneMatch(c -> c.square().equals("H5")));
    }

    @Test
    void unrelatedMoveLeavingAlreadyHangingBishopIsNotAnOffer() throws Exception {
        PlayedMove unrelated = move(BEFORE, "a2a3");
        assertEquals(300, exchange.evaluateExchange(unrelated.afterFen(), Square.C4));
        assertTrue(service.detectSacrifices(unrelated).isEmpty());
    }

    @Test
    void anOffSquareCheckWithoutMateCannotProvideMateEvidence() throws Exception {
        PlayedMove unrelated = move(BEFORE, "f1d1");
        Board acceptance = board(unrelated.afterFen());
        play(acceptance, "c5c4");
        play(acceptance, "h5e8");
        assertTrue(acceptance.isKingAttacked());
        assertFalse(acceptance.legalMoves().isEmpty());
        // Material regain is a separate proof; this move must never claim mate.
        assertTrue(service.detectSacrifices(unrelated).stream()
                .flatMap(candidate -> candidate.retainedOfferEvidence().stream())
                .noneMatch(RetainedOfferEvidence::mating));
    }

    @Test
    void existingMateCompensationCannotCreditAnUnrelatedMove() throws Exception {
        String alreadyProtected = rfe1().afterFen().replace(" b ", " w ");
        assertTrue(service.detectSacrifices(move(alreadyProtected, "a2a3")).isEmpty());
    }

    @Test
    void onePoisonedCaptureCannotHideAnotherSafeAcceptance() throws Exception {
        // Qxc4 still permits Qe8#, but Nxc4+ checks the white king on d2.
        String before = "rnbk1bnr/pp4p1/1np2p1p/2qP3Q/2B2B2/2N2N2/PP1K1PPP/R4R2 w - - 1 13";
        PlayedMove offer = move(before, "f1e1");
        Board poisoned = board(offer.afterFen());
        play(poisoned, "c5c4");
        play(poisoned, "h5e8");
        assertTrue(poisoned.isKingAttacked());
        assertTrue(poisoned.legalMoves().isEmpty());

        Board safe = board(offer.afterFen());
        play(safe, "b6c4");
        assertTrue(safe.isKingAttacked());
        assertFalse(safe.legalMoves().stream().anyMatch(m -> m.toString().equals("h5e8")));
        assertTrue(service.detectSacrifices(offer).stream().noneMatch(c -> c.square().equals("C4")));
    }

    @Test
    void materialRegainAfterAcceptanceReducesNetSacrificeWithoutMate() throws Exception {
        PlayedMove move = materialRegainMove();
        assertEquals("a2c1", move.uci());
        assertEquals(300, exchange.evaluateExchange(move.beforeFen().replace(" w ", " b "), Square.C4));
        assertEquals(300, exchange.evaluateExchange(move.afterFen(), Square.C4));

        Board acceptance = board(move.afterFen());
        play(acceptance, "d4c4");
        play(acceptance, "a1a7");
        assertEquals(Piece.WHITE_ROOK, acceptance.getPiece(Square.A7));
        assertFalse(acceptance.isKingAttacked() && acceptance.legalMoves().isEmpty(),
                "Rxa7 must not be mate");

        var candidates = service.detectSacrifices(move);
        assertEquals(1, candidates.size());
        var bishop = candidates.getFirst();
        assertEquals("C4", bishop.square());
        assertEquals(300, bishop.beforeRisk());
        assertEquals(300, bishop.afterRisk());
        assertEquals(200, bishop.sacrificeValue(), "300 offered minus the 100 forced regain");
        assertFalse(bishop.movedPiece());
        assertEquals(List.of(new RetainedOfferEvidence("d4c4", null, 100)),
                bishop.retainedOfferEvidence());
    }

    @Test
    void materialRegainRecoveringTheWholeOfferIsNotASacrifice() throws Exception {
        // A black rook on a7 makes the new Rxa7 regain 500, more than the 300 offer.
        // The b2 bishop keeps the a1 rook from becoming a separate SEE candidate.
        PlayedMove move = move("7k/r7/8/8/2Bq4/8/NB6/RK6 w - - 0 1", "a2c1");
        assertTrue(service.detectSacrifices(move).isEmpty());
    }

    @Test
    void movedPieceRetainedOfferWithNewMateIsDetected() throws Exception {
        PlayedMove move = movedOffer();
        assertEquals("c3d5", move.uci());
        assertEquals(300, exchange.evaluateExchange(move.beforeFen().replace(" w ", " b "), Square.C3));
        assertEquals(300, exchange.evaluateExchange(move.afterFen(), Square.D5));

        Board acceptance = board(move.afterFen());
        play(acceptance, "e4d5");
        play(acceptance, "e1e8");
        assertTrue(acceptance.isKingAttacked());
        assertTrue(acceptance.legalMoves().isEmpty(), "Re8 must be mate");

        var candidates = service.detectSacrifices(move);
        var knight = candidates.stream()
                .filter(c -> c.square().equals("D5")).findFirst().orElseThrow();
        assertTrue(knight.movedPiece());
        assertEquals(300, knight.beforeRisk());
        assertEquals(300, knight.afterRisk());
        assertEquals(300, knight.sacrificeValue());
        assertEquals(List.of(new RetainedOfferEvidence("e4d5", "e1e8")),
                knight.retainedOfferEvidence());
    }

    @Test
    void colorReflectedPositionDetectsBlackOfferWithoutPlayerOrSquareSpecialCases() throws Exception {
        String[] fields = BEFORE.split(" ");
        String[] ranks = fields[0].split("/");
        StringBuilder placement = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            if (!placement.isEmpty()) placement.append('/');
            for (char c : ranks[rank].toCharArray()) {
                placement.append(Character.isUpperCase(c) ? Character.toLowerCase(c) : Character.toUpperCase(c));
            }
        }
        PlayedMove black = move(placement + " b - - 1 13", "f8e8");
        var bishop = service.detectSacrifices(black).stream()
                .filter(c -> c.square().equals("C5")).findFirst().orElseThrow();
        assertEquals("b", bishop.piece());
        assertEquals(300, bishop.sacrificeValue());
        assertEquals(List.of(new RetainedOfferEvidence("c4c5", "h4e1")), bishop.retainedOfferEvidence());
    }
}
