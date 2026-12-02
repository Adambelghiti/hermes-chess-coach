package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.RetainedOfferEvidence;
import com.hermeschesscoach.dto.SacrificeCandidate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class SacrificeDetectionService {

    private final StaticExchangeService exchangeService;
    private final MaterialEvaluationService materialService;

    public SacrificeDetectionService(
            StaticExchangeService exchangeService,
            MaterialEvaluationService materialService) {

        this.exchangeService = exchangeService;
        this.materialService = materialService;
    }

    public List<SacrificeCandidate> detectSacrifices(
            PlayedMove move) throws InterruptedException {

        ReviewExecution.checkpoint();

        Board afterBoard = new Board();
        afterBoard.loadFromFen(move.afterFen());

        Side playerSide = Side.valueOf(move.color());

        Square from = Square.valueOf(
                move.uci().substring(0, 2).toUpperCase()
        );

        Square to = Square.valueOf(
                move.uci().substring(2, 4).toUpperCase()
        );

        String beforeThreatFen =
                createOpponentFen(move.beforeFen(), playerSide);

        List<SacrificeCandidate> candidates =
                new ArrayList<>();
        RetainedOfferSearch retainedOffers = null;

        // Inspect every remaining piece of the player.
        for (Square square : Square.values()) {

            ReviewExecution.checkpoint();

            if (square == Square.NONE) {
                continue;
            }

            Piece piece = afterBoard.getPiece(square);

            if (piece == Piece.NONE
                    || piece.getPieceSide() != playerSide) {
                continue;
            }

            int pieceValue = materialService.getPieceValue(
                    piece.getFenSymbol().charAt(0)
            );

            // Ignore kings.
            if (pieceValue == 0) {
                continue;
            }

            // Identify whether this is the moved piece.
            boolean movedPiece = square == to;

            // Locate the same piece before the move.
            Square previousSquare =
                    movedPiece ? from : square;

            // Calculate the previous material risk.
            int beforeRisk = exchangeService.evaluateExchange(
                    beforeThreatFen,
                    previousSquare
            );

            // Calculate the new material risk.
            int afterRisk = exchangeService.evaluateExchange(
                    move.afterFen(),
                    square
            );

            // Measure the newly created material risk.
            int sacrificeValue =
                    Math.max(0, afterRisk - beforeRisk);

            List<RetainedOfferEvidence> evidence = List.of();
            if (sacrificeValue == 0) {
                // Retained offers are a separate proof, not a relaxation of SEE.
                // Pawns and reduced/zero risk remain out of scope.
                if (pieceValue < 300 || beforeRisk <= 0 || afterRisk != beforeRisk) {
                    continue;
                }
                if (retainedOffers == null) {
                    retainedOffers = new RetainedOfferSearch(beforeThreatFen, move.afterFen());
                }
                // A moved piece is compared at its origin and destination; an
                // unmoved piece keeps the stricter identical-acceptance gate.
                evidence = movedPiece
                        ? retainedOffers.find(from, to, false, true)
                        : retainedOffers.find(square, square, true, true);
                if (evidence.isEmpty()) continue;

                // Mate evidence justifies the offer but does not reduce its
                // material value. A proved material regain does reduce it.
                int guaranteedRegain = evidence.stream()
                        .filter(item -> !item.mating())
                        .mapToInt(RetainedOfferEvidence::regainedMaterial)
                        .min()
                        .orElse(0);
                sacrificeValue = Math.max(0, afterRisk - guaranteedRegain);
                if (sacrificeValue == 0) continue;
            }

            candidates.add(new SacrificeCandidate(
                    square.name(),
                    piece.getFenSymbol(),
                    pieceValue,
                    beforeRisk,
                    afterRisk,
                    sacrificeValue,
                    movedPiece,
                    evidence
            ));
        }

        return candidates;
    }

    private String createOpponentFen(
            String fen, Side playerSide) {

        String[] parts = fen.split(" ");

        // Give the opponent the hypothetical move.
        parts[1] = playerSide == Side.WHITE ? "b" : "w";

        // Clear en passant rights.
        parts[3] = "-";

        return String.join(" ", parts);
    }
}
