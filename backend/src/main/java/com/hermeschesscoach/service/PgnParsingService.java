package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.game.Game;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.pgn.GameLoader;
import com.hermeschesscoach.dto.PgnAnalysisResponse;
import org.springframework.stereotype.Service;

import java.util.Arrays;

@Service
public class PgnParsingService {

    public PgnAnalysisResponse parse(String pgn) throws Exception {


        // TODO 3 : Charger le PGN dans un objet Game
        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        // TODO 4 : Charger le texte des coups
        game.loadMoveText();

        // TODO 5 : Créer un Board
        Board board = new Board();

        // TODO 6 : Rejouer tous les demi-coups
        for (Move move: game.getHalfMoves()){
            board.doMove(move);
        }

        // TODO 7 : Récupérer les deux joueurs et
        // le nombre de demi-coups
        String black= game.getBlackPlayer().getName();
        String white= game.getWhitePlayer().getName();
        int moveCount= game.getHalfMoves().size();

        // TODO 8 : Construire et retourner
        // un PgnAnalysisResponse
        return new PgnAnalysisResponse(white, black , moveCount, board.getFen());
    }
}