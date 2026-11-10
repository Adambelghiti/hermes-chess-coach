package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChessPositionService {

    public List<String> getPositionHistory(String san) throws Exception {

        // TODO 1 : Créer une MoveList
        MoveList moves = new MoveList();
        // TODO 2 : Charger la séquence SAN
        moves.loadFromSan(san);
        // TODO 3 : Créer un Board
        Board board = new Board();
        // TODO 4 : Créer une ArrayList<String>
        // appelée positions
        List<String> positions= new ArrayList<>();
        // TODO 5 : Ajouter la position initiale
        positions.add(board.getFen());
        // TODO 6 : Parcourir les coups
        for(Move move : moves){
        // TODO 7 : Appliquer chaque coup
            board.doMove(move);
        // TODO 8 : Ajouter le FEN après chaque coup
            positions.add(board.getFen());
        }
        // TODO 9 : Retourner la liste
        return positions;
    }
}