package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.game.Game;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.pgn.GameLoader;
import com.hermeschesscoach.dto.PgnAnalysisResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
public class PgnParsingService {

    public PgnAnalysisResponse parse(String pgn) throws Exception {
        //  Charger le PGN dans un objet Game
        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        //  Charger le texte des coups
        game.loadMoveText();

        //  Créer un Board
        Board board = new Board();

        for (Move move: game.getHalfMoves()){
            board.doMove(move);
        }

        //  Récupérer les deux joueurs et
        // le nombre de demi-coups
        String black= game.getBlackPlayer().getName();
        String white= game.getWhitePlayer().getName();
        int moveCount= game.getHalfMoves().size();

        //  Construire et retourner
        // un PgnAnalysisResponse
        return new PgnAnalysisResponse(white, black , moveCount, board.getFen());
    }

    public List<String> getPositionHistory(String pgn) throws Exception {

        //  Charger le PGN dans un objet Game
        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );
        game.loadMoveText();
        Board board = new Board();
        List<String> positions= new ArrayList<>();
        //  Ajouter le FEN initial
        positions.add(board.getFen());
        //   Parcourir les demi-coups de game
        for (Move move: game.getHalfMoves()){
        //  Appliquer chaque coup sur board
            board.doMove(move);
            // Ajouter le nouveau FEN à positions
            positions.add(board.getFen());
        }
        //  Retourner positions
        return positions;
    }
}